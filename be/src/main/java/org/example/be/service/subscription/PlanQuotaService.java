package org.example.be.service.subscription;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.example.be.dto.subscription.SubscriptionDtos.StorageUsage;
import org.example.be.dto.subscription.SubscriptionDtos.TeacherStorageAddonResponse;
import org.example.be.dto.subscription.SubscriptionDtos.UsageMetric;
import org.example.be.dto.subscription.SubscriptionDtos.UsageResponse;
import org.example.be.exception.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Plan quotas shared by every "add something" path: active students, open classes and storage (plan bytes + storage
 * add-ons in force). Exceeding a quota after a downgrade or expiry keeps all data; only new records are blocked.
 * Storage used is always recomputed from {@code platform.stored_files}; {@code teacher_profiles.storage_used_bytes} is
 * only a cache refreshed here.
 */
@Service
@RequiredArgsConstructor
public class PlanQuotaService {

    /** File purposes counted towards the storage quota (files the teacher uploads; generated files are free). */
    public static final List<String> QUOTA_FILE_PURPOSES = List.of("MATERIAL", "REPORT_TEMPLATE", "TEACHER_AVATAR", "TEACHER_COVER");

    private static final String MAX_ACTIVE_STUDENTS = "MAX_ACTIVE_STUDENTS";
    private static final String MAX_OPEN_CLASSES = "MAX_OPEN_CLASSES";
    private static final String MAX_STORAGE_BYTES = "MAX_STORAGE_BYTES";
    private static final long KB = 1024;
    private static final long MB = KB * 1024;
    private static final long GB = MB * 1024;

    private final JdbcClient jdbc;
    private final EntityManager entityManager;
    private final SubscriptionService subscriptionService;
    private final StorageAddonService storageAddonService;

    /**
     * Rejects (400) a new active student when the plan's active-student limit is reached. Must be called inside the
     * caller's transaction before the new or re-activated relationship is written; holds a row lock on teacher_profiles
     * until commit so two concurrent requests cannot both pass.
     */
    @Transactional
    public void requireStudentSlot(Long teacherId) {
        lockTeacher(teacherId);
        Long max = subscriptionService.limitFor(teacherId, MAX_ACTIVE_STUDENTS);
        if (max == null) {
            return;
        }
        entityManager.flush();
        long count = jdbc.sql("select count(*) from identity.teacher_students where teacher_id = ? and relationship_status = 'ACTIVE'")
                .param(teacherId).query(Long.class).single();
        if (count >= max) {
            throw ApiException.badRequest("Gói hiện tại chỉ cho phép tối đa " + max + " học viên đang học (đang có " + count
                    + "). Hãy cho bớt học viên nghỉ hoặc nâng gói.");
        }
    }

    /**
     * Rejects (400) a new or re-opened class when the plan's open-class limit (ACTIVE + PAUSED) is reached. Must be
     * called inside the caller's transaction before the class is written; holds a row lock on teacher_profiles until
     * commit.
     */
    @Transactional
    public void requireClassSlot(Long teacherId) {
        lockTeacher(teacherId);
        Long max = subscriptionService.limitFor(teacherId, MAX_OPEN_CLASSES);
        if (max == null) {
            return;
        }
        entityManager.flush();
        long count = jdbc.sql("""
                        select count(*) from classroom.classes
                        where teacher_id = ? and class_status in ('ACTIVE', 'PAUSED') and deleted_at is null
                        """).param(teacherId).query(Long.class).single();
        if (count >= max) {
            throw ApiException.badRequest("Gói hiện tại chỉ cho phép tối đa " + max + " lớp đang mở (đang có " + count
                    + "). Hãy kết thúc bớt lớp hoặc nâng gói.");
        }
    }

    /**
     * Rejects (400) a file that would push the teacher over the effective storage limit (plan + add-ons in force).
     * A non-positive {@code additionalBytes} (replacing a file by a smaller one) is always allowed. Must be called
     * inside the caller's transaction before the file is stored; holds a row lock on teacher_profiles until commit.
     *
     * @param additionalBytes size of the new file, or new size minus old size when replacing a file
     */
    @Transactional
    public void requireStorage(Long teacherId, long additionalBytes) {
        if (additionalBytes <= 0) {
            return;
        }
        lockTeacher(teacherId);
        Long limit = effectiveStorageLimit(teacherId);
        if (limit == null) {
            return;
        }
        entityManager.flush();
        long used = storageUsed(teacherId);
        if (used + additionalBytes > limit) {
            throw ApiException.badRequest("Vượt dung lượng lưu trữ: đã dùng " + formatBytes(used) + " / " + formatBytes(limit)
                    + ", tệp mới cần thêm " + formatBytes(additionalBytes)
                    + ". Hãy xoá bớt tệp, mua thêm dung lượng hoặc nâng gói.");
        }
    }

    /**
     * Recomputes the cached {@code teacher_profiles.storage_used_bytes} from the non-deleted quota files. Call after
     * adding or deleting a teacher file, in the same transaction (pending JPA changes are flushed first).
     */
    @Transactional
    public void refreshStorageUsage(Long teacherId) {
        entityManager.flush();
        jdbc.sql("""
                        update identity.teacher_profiles set storage_used_bytes = coalesce((
                          select sum(f.size_bytes) from platform.stored_files f
                          where f.owner_user_id = :teacherId and f.deleted_at is null and f.file_purpose in (:purposes)), 0)
                        where user_id = :teacherId
                        """).param("teacherId", teacherId).param("purposes", QUOTA_FILE_PURPOSES).update();
    }

    /** Fresh total of bytes counted towards the quota (non-deleted MATERIAL, REPORT_TEMPLATE, TEACHER_AVATAR, TEACHER_COVER). */
    @Transactional(readOnly = true)
    public long storageUsed(Long teacherId) {
        return jdbc.sql("""
                        select coalesce(sum(size_bytes), 0) from platform.stored_files
                        where owner_user_id = :teacherId and deleted_at is null and file_purpose in (:purposes)
                        """).param("teacherId", teacherId).param("purposes", QUOTA_FILE_PURPOSES).query(Long.class).single();
    }

    /** Plan storage limit plus the extra bytes of add-ons in force; null when the plan has no storage limit. */
    @Transactional(readOnly = true)
    public Long effectiveStorageLimit(Long teacherId) {
        Long plan = subscriptionService.limitFor(teacherId, MAX_STORAGE_BYTES);
        return plan == null ? null : plan + storageAddonService.activeExtraBytes(teacherId);
    }

    /** Usage overview of the teacher's plan: students, classes and storage against their limits, plus add-ons in force. */
    @Transactional(readOnly = true)
    public UsageResponse usage(Long teacherId) {
        Map<String, Object> plan = jdbc.sql("""
                        select p.id, p.plan_code, p.plan_name from subscription.subscription_plans p
                        where p.id = coalesce(
                          (select plan_id from subscription.teacher_subscriptions
                           where teacher_id = ? and subscription_status in ('TRIAL', 'ACTIVE')
                             and (current_period_end is null or current_period_end > now())),
                          (select id from subscription.subscription_plans where is_default_plan))
                        """).param(teacherId).query().singleRow();
        Map<String, Long> limits = new HashMap<>();
        jdbc.sql("select limit_code, limit_value from subscription.subscription_plan_limits where plan_id = ?")
                .param(plan.get("id"))
                .query(rs -> {
                    limits.put(rs.getString("limit_code"), (Long) rs.getObject("limit_value"));
                });
        Map<String, Object> counts = jdbc.sql("""
                        select (select count(*) from identity.teacher_students
                                where teacher_id = ? and relationship_status = 'ACTIVE') as students,
                               (select count(*) from classroom.classes
                                where teacher_id = ? and class_status in ('ACTIVE', 'PAUSED') and deleted_at is null) as classes
                        """).params(teacherId, teacherId).query().singleRow();
        Map<String, Object> bytes = jdbc.sql("""
                        select coalesce(sum(size_bytes) filter (where file_purpose = 'MATERIAL'), 0) as material,
                               coalesce(sum(size_bytes) filter (where file_purpose = 'REPORT_TEMPLATE'), 0) as template,
                               coalesce(sum(size_bytes) filter (where file_purpose in ('TEACHER_AVATAR', 'TEACHER_COVER')), 0) as images
                        from platform.stored_files
                        where owner_user_id = :teacherId and deleted_at is null and file_purpose in (:purposes)
                        """).param("teacherId", teacherId).param("purposes", QUOTA_FILE_PURPOSES).query().singleRow();
        List<TeacherStorageAddonResponse> addons = storageAddonService.activeAddons(teacherId);
        long addonBytes = addons.stream().mapToLong(TeacherStorageAddonResponse::extraBytes).sum();
        long material = ((Number) bytes.get("material")).longValue();
        long template = ((Number) bytes.get("template")).longValue();
        long images = ((Number) bytes.get("images")).longValue();
        long used = material + template + images;
        Long planLimit = limits.get(MAX_STORAGE_BYTES);
        Long limit = planLimit == null ? null : planLimit + addonBytes;
        StorageUsage storage = new StorageUsage(used, planLimit, addonBytes, limit, material, template, images,
                limit != null && used * 5 >= limit * 4, limit != null && used >= limit, limit != null && used > limit);
        UsageMetric students = metric(((Number) counts.get("students")).longValue(), limits.get(MAX_ACTIVE_STUDENTS));
        UsageMetric classes = metric(((Number) counts.get("classes")).longValue(), limits.get(MAX_OPEN_CLASSES));
        return new UsageResponse((String) plan.get("plan_code"), (String) plan.get("plan_name"), students, classes, storage,
                addons, students.overLimit() || classes.overLimit() || storage.overLimit());
    }

    /**
     * Human-readable size with a decimal comma and base 1024: below 1 MB "x KB" (rounded up), below 1 GB "x,y MB",
     * otherwise "x,y GB"; a trailing ",0" is dropped.
     */
    public static String formatBytes(long bytes) {
        if (bytes < MB) {
            return Math.ceilDiv(Math.max(bytes, 0), KB) + " KB";
        }
        boolean giga = bytes >= GB;
        double value = (double) bytes / (giga ? GB : MB);
        String text = String.format(Locale.ROOT, "%.1f", value).replace('.', ',');
        if (text.endsWith(",0")) {
            text = text.substring(0, text.length() - 2);
        }
        return text + (giga ? " GB" : " MB");
    }

    /** Locks the teacher's profile row until the end of the caller's transaction (serialises count-then-insert). */
    private void lockTeacher(Long teacherId) {
        jdbc.sql("select user_id from identity.teacher_profiles where user_id = ? for update").param(teacherId)
                .query(Long.class).optional();
    }

    /** Usage metric: full when used reaches the limit, over when it exceeds it; an unlimited (null) limit is never full. */
    private static UsageMetric metric(long used, Long limit) {
        return new UsageMetric(used, limit, limit != null && used >= limit, limit != null && used > limit);
    }
}
