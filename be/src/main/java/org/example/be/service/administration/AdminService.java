package org.example.be.service.administration;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.administration.AdminDtos.AdminOverviewResponse;
import org.example.be.dto.administration.AdminDtos.AdminUserDetailResponse;
import org.example.be.dto.administration.AdminDtos.AdminUserResponse;
import org.example.be.dto.administration.AdminDtos.DailyCount;
import org.example.be.dto.administration.AdminDtos.DailyEmails;
import org.example.be.dto.administration.AdminDtos.MonthlyRevenue;
import org.example.be.dto.administration.AdminDtos.StorageByPurpose;
import org.example.be.dto.administration.AdminDtos.SystemStatsResponse;
import org.example.be.entity.administration.UserFeedback;
import org.example.be.repository.administration.UserFeedbackRepository;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.RefreshTokenRepository;
import org.example.be.auth.repository.UserRepository;
import org.example.be.dto.PageResponse;
import org.example.be.dto.audit.AuditDtos.AdminAuditLogResponse;
import org.example.be.service.audit.AuditLogQueryService;
import org.example.be.service.audit.AuditLogService;
import org.example.be.util.ExcelKit;
import org.example.be.exception.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The single admin sees system-wide counts and account metadata, never the teachers' business data
 * (attendance, tuition, grades).
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final UserFeedbackRepository feedbackRepository;
    private final AuditLogService auditLogService;
    private final AuditLogQueryService auditLogQueryService;
    private final JdbcClient jdbc;

    /**
     * System overview: teacher/student/class counts, new feedback, active subscribers per plan and daily sign-ups for
     * 30 days.
     */
    @Transactional(readOnly = true)
    public AdminOverviewResponse overview() {
        Map<String, Long> byPlan = new LinkedHashMap<>();
        jdbc.sql("""
                        select p.plan_code, count(s.id) as subscribers
                        from subscription.subscription_plans p
                        left join subscription.teacher_subscriptions s on s.plan_id = p.id and s.subscription_status in ('TRIAL', 'ACTIVE')
                          and (s.current_period_end is null or s.current_period_end > now())
                        group by p.plan_code, p.display_order order by p.display_order
                        """)
                .query(rs -> {
                    byPlan.put(rs.getString("plan_code"), rs.getLong("subscribers"));
                });
        List<DailyCount> signups = jdbc.sql("""
                        select to_char(d.day, 'YYYY-MM-DD') as day,
                               (select count(*) from identity.users u
                                where u.role <> 'ADMIN' and (u.created_at at time zone 'Asia/Ho_Chi_Minh')::date = d.day) as total
                        from generate_series((now() at time zone 'Asia/Ho_Chi_Minh')::date - 29,
                                             (now() at time zone 'Asia/Ho_Chi_Minh')::date, interval '1 day') as d(day)
                        order by d.day
                        """)
                .query((rs, i) -> new DailyCount(rs.getString("day"), rs.getLong("total"))).list();
        long classCount = jdbc.sql("select count(*) from classroom.classes where deleted_at is null").query(Long.class).single();
        List<MonthlyRevenue> revenue = jdbc.sql("""
                        select to_char(m.month, 'YYYY-MM') as month,
                               (select coalesce(sum(p.amount), 0) from subscription.subscription_payments p
                                where p.payment_status = 'CONFIRMED'
                                  and date_trunc('month', p.confirmed_at at time zone 'Asia/Ho_Chi_Minh') = m.month) as revenue,
                               (select count(*) from subscription.subscription_payments p
                                where p.payment_status = 'CONFIRMED'
                                  and date_trunc('month', p.confirmed_at at time zone 'Asia/Ho_Chi_Minh') = m.month) as payments,
                               (select count(*) from identity.users u
                                where u.role = 'TEACHER'
                                  and date_trunc('month', u.created_at at time zone 'Asia/Ho_Chi_Minh') = m.month) as teachers
                        from generate_series(date_trunc('month', now() at time zone 'Asia/Ho_Chi_Minh') - interval '5 months',
                                             date_trunc('month', now() at time zone 'Asia/Ho_Chi_Minh'), interval '1 month') as m(month)
                        order by m.month
                        """)
                .query((rs, i) -> new MonthlyRevenue(rs.getString("month"), rs.getLong("revenue"), rs.getLong("payments"),
                        rs.getLong("teachers"))).list();
        Map<String, Object> pending = jdbc.sql("""
                        select count(*) as n, coalesce(sum(amount), 0) as amount
                        from subscription.subscription_payments where payment_status = 'PENDING'
                        """).query().singleRow();
        Map<String, Object> deletions = jdbc.sql("""
                        select count(*) as n,
                               count(*) filter (where created_at + make_interval(days => ?) <= now() + make_interval(days => ?)) as urgent,
                               min(created_at) as oldest
                        from administration.personal_data_deletion_requests where request_status in ('RECEIVED', 'IN_PROGRESS')
                        """).params(DataDeletionRequestService.DEADLINE_DAYS, DataDeletionRequestService.URGENT_DAYS)
                .query().singleRow();
        Timestamp oldest = (Timestamp) deletions.get("oldest");
        Instant nextDue = oldest == null ? null : oldest.toInstant().plus(DataDeletionRequestService.DEADLINE_DAYS, ChronoUnit.DAYS);
        return new AdminOverviewResponse(userRepository.countByRoleAndDeletedAtIsNull(UserRole.TEACHER),
                userRepository.countByRoleAndDeletedAtIsNull(UserRole.STUDENT), classCount,
                feedbackRepository.countByFeedbackStatus(UserFeedback.Status.NEW), byPlan, signups, revenue,
                ((Number) pending.get("n")).longValue(), ((Number) pending.get("amount")).longValue(),
                ((Number) deletions.get("n")).longValue(), ((Number) deletions.get("urgent")).longValue(), nextDue);
    }

    /**
     * Paged account search (max 100 per page, newest first) by role, status, teacher plan (FREE when no paid plan) and a
     * keyword in name, email or username; the admin itself is never listed.
     */
    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> users(UserRole role, AccountStatus status, String plan, String keyword, int page, int size) {
        int pageSize = Math.max(1, Math.min(size, 100));
        int pageNumber = Math.max(0, page);
        Object[] params = userFilterParams(role, status, plan, keyword);
        long total = jdbc.sql("select count(*) " + USER_FILTER).params(params).query(Long.class).single();
        Object[] pagedParams = java.util.Arrays.copyOf(params, params.length + 2);
        pagedParams[params.length] = pageSize;
        pagedParams[params.length + 1] = (long) pageNumber * pageSize;
        List<AdminUserResponse> content = jdbc.sql(USER_COLUMNS + USER_FILTER + " order by u.created_at desc limit ? offset ?")
                .params(pagedParams).query((rs, i) -> toAdminUser(rs)).list();
        return new PageResponse<>(content, pageNumber, pageSize, total, (int) ((total + pageSize - 1) / pageSize));
    }

    /**
     * Excel of the accounts matching the same filters (at most 10 000 rows). Audited ({@code USERS_EXPORTED}), hence
     * a read-write transaction.
     */
    @Transactional
    public byte[] exportUsers(Long adminUserId, UserRole role, AccountStatus status, String plan, String keyword) {
        List<AdminUserResponse> users = jdbc.sql(USER_COLUMNS + USER_FILTER + " order by u.created_at desc limit 10000")
                .params(userFilterParams(role, status, plan, keyword)).query((rs, i) -> toAdminUser(rs)).list();
        Map<String, Object> filters = new java.util.LinkedHashMap<>();
        filters.put("rowCount", users.size());
        if (role != null) {
            filters.put("role", role.name());
        }
        if (status != null) {
            filters.put("status", status.name());
        }
        if (StringUtils.hasText(plan)) {
            filters.put("plan", plan.trim().toUpperCase(Locale.ROOT));
        }
        if (StringUtils.hasText(keyword)) {
            // Only record that a keyword was used: admins often search by email, which must not land in the audit log
            filters.put("keywordUsed", true);
        }
        auditLogService.record(adminUserId, null, "USERS_EXPORTED", "users", adminUserId, null, filters);
        java.time.format.DateTimeFormatter format = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
                .withZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        return ExcelKit.table("Người dùng", List.of(
                new ExcelKit.Column<AdminUserResponse>("ID", 8, AdminUserResponse::id),
                new ExcelKit.Column<AdminUserResponse>("Họ tên", 28, AdminUserResponse::displayName),
                new ExcelKit.Column<AdminUserResponse>("Vai trò", 12, u -> u.role() == UserRole.TEACHER ? "Giáo viên" : "Học viên"),
                new ExcelKit.Column<AdminUserResponse>("Email", 30, AdminUserResponse::email),
                new ExcelKit.Column<AdminUserResponse>("Gói", 10, AdminUserResponse::planCode),
                new ExcelKit.Column<AdminUserResponse>("Trạng thái", 14, u -> u.accountStatus().name()),
                new ExcelKit.Column<AdminUserResponse>("Ngày tạo", 18, u -> format.format(u.createdAt())),
                new ExcelKit.Column<AdminUserResponse>("Đăng nhập cuối", 18,
                        u -> u.lastLoginAt() == null ? null : format.format(u.lastLoginAt()))), users);
    }

    private static final String USER_COLUMNS = """
            select u.id, u.role, u.email, u.username, u.account_status, u.last_login_at, u.created_at,
                   coalesce(tp.full_name, st.display_name, u.email, u.username) as display_name,
                   case when u.role = 'TEACHER' then coalesce(v.plan_code, 'FREE') end as plan_code
            """;

    private static final String USER_FILTER = """
            from identity.users u
            left join profile.teacher_profiles tp on tp.user_id = u.id
            left join profile.students st on st.user_id = u.id
            left join subscription.teacher_current_subscriptions_view v on v.teacher_id = u.id
            where u.deleted_at is null and u.role <> 'ADMIN'
              and (cast(? as varchar) is null or u.role = ?)
              and (cast(? as varchar) is null or u.account_status = ?)
              and (cast(? as varchar) is null or (u.role = 'TEACHER' and coalesce(v.plan_code, 'FREE') = ?))
              and (cast(? as varchar) is null or lower(coalesce(u.email, '')) like ? or lower(coalesce(u.username, '')) like ?
                   or lower(coalesce(tp.full_name, st.display_name, '')) like ?)
            """;

    /** Positional parameters of {@link #USER_FILTER} (each filter is passed twice: null check and value). */
    private static Object[] userFilterParams(UserRole role, AccountStatus status, String plan, String keyword) {
        String roleName = role == null ? null : role.name();
        String statusName = status == null ? null : status.name();
        String planCode = StringUtils.hasText(plan) ? plan.trim().toUpperCase(Locale.ROOT) : null;
        String like = StringUtils.hasText(keyword) ? "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%" : null;
        return new Object[]{roleName, roleName, statusName, statusName, planCode, planCode, like, like, like, like};
    }

    /** Maps a row of the admin user query. */
    private static AdminUserResponse toAdminUser(java.sql.ResultSet rs) throws java.sql.SQLException {
        java.sql.Timestamp lastLogin = rs.getTimestamp("last_login_at");
        return new AdminUserResponse(rs.getLong("id"), UserRole.valueOf(rs.getString("role")), rs.getString("display_name"),
                rs.getString("email"), rs.getString("username") != null, AccountStatus.valueOf(rs.getString("account_status")),
                lastLogin == null ? null : lastLogin.toInstant(), rs.getTimestamp("created_at").toInstant(),
                rs.getString("plan_code"));
    }

    /** Paged account search by role and keyword only (see the full filter overload). */
    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> users(UserRole role, String keyword, int page, int size) {
        return users(role, null, null, keyword, page, size);
    }

    /** Locks (revoking all sessions) or unlocks a non-admin account; audited. */
    @Transactional
    public void setLocked(Long adminUserId, Long userId, boolean locked) {
        User user = userRepository.findById(userId).filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("tài khoản"));
        if (user.getRole() == UserRole.ADMIN) {
            throw ApiException.forbidden();
        }
        AccountStatus before = user.getAccountStatus();
        user.setAccountStatus(locked ? AccountStatus.LOCKED : AccountStatus.ACTIVE);
        if (locked) {
            refreshTokenRepository.revokeAllForUser(userId, Instant.now());
        }
        auditLogService.record(adminUserId, null, locked ? "USER_LOCKED" : "USER_UNLOCKED", "users", userId,
                Map.of("status", before.name()), Map.of("status", user.getAccountStatus().name()));
    }

    /**
     * Overview of one account: login methods, open sessions, plan and usage counters (classes, students, files).
     * Business content (attendance, tuition, answers) is deliberately not included.
     */
    @Transactional(readOnly = true)
    public AdminUserDetailResponse userDetail(Long userId) {
        User user = requireManagedUser(userId);
        Map<String, Object> row = jdbc.sql("""
                        select coalesce(tp.full_name, st.display_name, u.email, u.username) as display_name,
                               g.provider_email as google_email, g.linked_at as google_linked_at,
                               (select count(*) from identity.refresh_tokens r
                                where r.user_id = u.id and r.revoked_at is null and r.expires_at > now()) as active_sessions,
                               v.plan_code, v.current_period_end,
                               (select count(*) from classroom.classes c where c.teacher_id = u.id and c.deleted_at is null) as class_count,
                               (select count(*) from profile.teacher_students ts where ts.teacher_id = u.id) as student_count,
                               (select coalesce(sum(f.size_bytes), 0) from common.stored_files f
                                where f.owner_user_id = u.id and f.deleted_at is null) as storage_bytes,
                               (select count(*) from common.stored_files f where f.owner_user_id = u.id and f.deleted_at is null) as file_count
                        from identity.users u
                        left join profile.teacher_profiles tp on tp.user_id = u.id
                        left join profile.students st on st.user_id = u.id
                        left join identity.user_external_identities g on g.user_id = u.id and g.provider = 'GOOGLE'
                        left join subscription.teacher_current_subscriptions_view v on v.teacher_id = u.id
                        where u.id = ?
                        """).param(userId).query().singleRow();
        boolean teacher = user.getRole() == UserRole.TEACHER;
        String planCode = teacher ? (row.get("plan_code") == null ? "FREE" : (String) row.get("plan_code")) : null;
        return new AdminUserDetailResponse(user.getId(), user.getRole(), (String) row.get("display_name"), user.getEmail(),
                user.getUsername(), user.getAccountStatus(), user.isMustChangePassword(), user.getPasswordHash() != null,
                (String) row.get("google_email"), instant(row.get("google_linked_at")),
                ((Number) row.get("active_sessions")).intValue(), user.getCreatedAt(), user.getLastLoginAt(),
                user.getLastActivityAt(), planCode, teacher ? instant(row.get("current_period_end")) : null,
                teacher ? ((Number) row.get("class_count")).longValue() : 0,
                teacher ? ((Number) row.get("student_count")).longValue() : 0,
                ((Number) row.get("storage_bytes")).longValue(), ((Number) row.get("file_count")).longValue());
    }

    /**
     * Forces a password change at the next sign-in and signs the user out everywhere; refused for accounts without a
     * password (Google only). Audited.
     */
    @Transactional
    public void forcePasswordChange(Long adminUserId, Long userId) {
        User user = requireManagedUser(userId);
        if (user.getPasswordHash() == null) {
            throw ApiException.badRequest("Tài khoản chỉ đăng nhập bằng Google, chưa có mật khẩu để buộc đổi");
        }
        user.setMustChangePassword(true);
        refreshTokenRepository.revokeAllForUser(userId, Instant.now());
        auditLogService.record(adminUserId, null, "USER_FORCE_PASSWORD_CHANGE", "users", userId, null, Map.of());
    }

    /**
     * Revokes every open refresh token of the account without locking it (access tokens expire within minutes).
     * Audited.
     *
     * @return number of sessions revoked
     */
    @Transactional
    public int revokeSessions(Long adminUserId, Long userId) {
        requireManagedUser(userId);
        int revoked = jdbc.sql("""
                        update identity.refresh_tokens set revoked_at = now()
                        where user_id = ? and revoked_at is null and expires_at > now()
                        """).param(userId).update();
        auditLogService.record(adminUserId, null, "USER_SESSIONS_REVOKED", "users", userId, null, Map.of("sessions", revoked));
        return revoked;
    }

    /**
     * Removes the Google link of an account (e.g. a compromised Google account) and signs it out. An account left
     * without a password sets one through "Quên mật khẩu" on its email. Audited.
     */
    @Transactional
    public void unlinkGoogle(Long adminUserId, Long userId) {
        User user = requireManagedUser(userId);
        Map<String, Object> identity = jdbc.sql("""
                        select provider_email from identity.user_external_identities where user_id = ? and provider = 'GOOGLE'
                        """).param(userId).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.badRequest("Tài khoản chưa liên kết Google"));
        if (user.getPasswordHash() == null && user.getEmail() == null) {
            throw ApiException.badRequest("Tài khoản không có mật khẩu hay email, gỡ Google sẽ không đăng nhập lại được");
        }
        jdbc.sql("delete from identity.user_external_identities where user_id = ? and provider = 'GOOGLE'").param(userId).update();
        refreshTokenRepository.revokeAllForUser(userId, Instant.now());
        Map<String, Object> oldValues = new HashMap<>();
        oldValues.put("googleEmail", maskEmail((String) identity.get("provider_email")));
        auditLogService.record(adminUserId, null, "USER_GOOGLE_UNLINKED", "users", userId, oldValues, Map.of());
    }

    /**
     * Masks an email for the append-only audit log: first character of the local part, then {@code ***} and the
     * domain ({@code su.co@gmail.com} becomes {@code s***@gmail.com}); {@code ***} when null or without "@".
     */
    private static String maskEmail(String email) {
        if (email == null || email.indexOf('@') < 1) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(email.indexOf('@'));
    }

    /** Storage per file purpose, email deliveries of the last 30 days and accounts active in the last 7 / 30 days. */
    @Transactional(readOnly = true)
    public SystemStatsResponse systemStats() {
        List<StorageByPurpose> storage = jdbc.sql("""
                        select file_purpose, coalesce(sum(size_bytes), 0) as bytes, count(*) as files
                        from common.stored_files where deleted_at is null
                        group by file_purpose order by bytes desc
                        """)
                .query((rs, i) -> new StorageByPurpose(rs.getString("file_purpose"), rs.getLong("bytes"), rs.getLong("files")))
                .list();
        List<DailyEmails> emails = jdbc.sql("""
                        select to_char(d.day, 'YYYY-MM-DD') as day,
                               count(e.id) filter (where e.delivery_status = 'SENT') as sent,
                               count(e.id) filter (where e.delivery_status = 'FAILED') as failed,
                               count(e.id) filter (where e.delivery_status = 'QUEUED') as queued
                        from generate_series((now() at time zone 'Asia/Ho_Chi_Minh')::date - 29,
                                             (now() at time zone 'Asia/Ho_Chi_Minh')::date, interval '1 day') as d(day)
                        left join notification.email_deliveries e
                               on e.created_at >= (d.day at time zone 'Asia/Ho_Chi_Minh')
                              and e.created_at < ((d.day + interval '1 day') at time zone 'Asia/Ho_Chi_Minh')
                        group by d.day order by d.day
                        """)
                .query((rs, i) -> new DailyEmails(rs.getString("day"), rs.getLong("sent"), rs.getLong("failed"),
                        rs.getLong("queued")))
                .list();
        long queued = jdbc.sql("select count(*) from notification.email_deliveries where delivery_status = 'QUEUED'")
                .query(Long.class).single();
        Map<String, Object> active = jdbc.sql("""
                        select count(*) filter (where coalesce(last_activity_at, last_login_at) > now() - interval '7 days') as d7,
                               count(*) filter (where coalesce(last_activity_at, last_login_at) > now() - interval '30 days') as d30
                        from identity.users where deleted_at is null and role <> 'ADMIN'
                        """).query().singleRow();
        return new SystemStatsResponse(storage.stream().mapToLong(StorageByPurpose::bytes).sum(),
                storage.stream().mapToLong(StorageByPurpose::files).sum(), storage,
                emails.stream().mapToLong(DailyEmails::sent).sum(), emails.stream().mapToLong(DailyEmails::failed).sum(),
                queued, emails, ((Number) active.get("d7")).longValue(), ((Number) active.get("d30")).longValue());
    }

    /** The admin's own actions and system jobs from the append-only audit log, newest first. */
    @Transactional(readOnly = true)
    public PageResponse<AdminAuditLogResponse> auditLogs(String action, int page, int size) {
        return auditLogQueryService.adminLogs(action, page, size);
    }

    /** Loads a live non-admin account; 404 when missing or deleted, 403 for the admin itself. */
    private User requireManagedUser(Long userId) {
        User user = userRepository.findById(userId).filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("tài khoản"));
        if (user.getRole() == UserRole.ADMIN) {
            throw ApiException.forbidden();
        }
        return user;
    }

    /** Converts a JDBC timestamp value (or null) to an Instant. */
    private static Instant instant(Object value) {
        return value == null ? null : ((Timestamp) value).toInstant();
    }
}
