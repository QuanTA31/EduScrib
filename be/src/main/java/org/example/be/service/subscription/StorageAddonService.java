package org.example.be.service.subscription;

import lombok.RequiredArgsConstructor;
import org.example.be.config.EduscribProperties;
import org.example.be.dto.subscription.SubscriptionDtos.PublicStorageAddonResponse;
import org.example.be.dto.subscription.SubscriptionDtos.StorageAddonOfferResponse;
import org.example.be.dto.subscription.SubscriptionDtos.StorageAddonRequest;
import org.example.be.dto.subscription.SubscriptionDtos.StorageAddonResponse;
import org.example.be.dto.subscription.SubscriptionDtos.TeacherStorageAddonResponse;
import org.example.be.exception.ApiException;
import org.example.be.service.audit.AuditLogService;
import org.example.be.service.notification.EmailService;
import org.example.be.service.notification.NotificationService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Storage add-ons: the admin-managed catalog (extra bytes + monthly/yearly VND price), the add-ons teachers own, their
 * prices (full cycle, or prorated to the end of the paid plan period) and their activation, renewal and expiry. Payments
 * themselves go through {@link SubscriptionBillingService} (a STORAGE_ADDON row of subscription_payments).
 */
@Service
@RequiredArgsConstructor
public class StorageAddonService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int RENEWAL_REMINDER_DAYS = 7;
    private static final long PRICE_STEP = 1_000;
    private static final long SECONDS_PER_DAY = 86_400;

    private final JdbcClient jdbc;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final EduscribProperties properties;

    // ----- admin catalog -----

    /** Every add-on of the catalog (on sale or not) with the number of teachers currently holding it. */
    @Transactional(readOnly = true)
    public List<StorageAddonResponse> adminAddons() {
        return jdbc.sql("""
                        select a.id, a.addon_code, a.addon_name, a.extra_bytes, a.monthly_price, a.yearly_price,
                               a.display_order, a.is_active,
                               count(t.id) filter (where t.addon_status = 'ACTIVE' and t.period_end > now()) as holders
                        from subscription.storage_addons a
                        left join subscription.teacher_storage_addons t on t.addon_id = a.id
                        group by a.id order by a.display_order, a.id
                        """)
                .query((rs, i) -> new StorageAddonResponse(rs.getLong("id"), rs.getString("addon_code"),
                        rs.getString("addon_name"), rs.getLong("extra_bytes"), rs.getLong("monthly_price"),
                        rs.getLong("yearly_price"), rs.getInt("display_order"), rs.getBoolean("is_active"),
                        rs.getLong("holders")))
                .list();
    }

    /** Admin creates a catalog add-on; 400 without a code, 409 when the code already exists. Audited. */
    @Transactional
    public StorageAddonResponse create(Long adminId, StorageAddonRequest request) {
        if (request.addonCode() == null || request.addonCode().isBlank()) {
            throw ApiException.badRequest("Nhập mã gói dung lượng");
        }
        boolean exists = jdbc.sql("select count(*) from subscription.storage_addons where addon_code = ?")
                .param(request.addonCode()).query(Long.class).single() > 0;
        if (exists) {
            throw ApiException.conflict("Mã gói dung lượng đã tồn tại");
        }
        Long id = jdbc.sql("""
                        insert into subscription.storage_addons
                          (addon_code, addon_name, extra_bytes, monthly_price, yearly_price, display_order, is_active, created_by_user_id)
                        values (?, ?, ?, ?, ?, ?, ?, ?) returning id
                        """)
                .params(request.addonCode(), request.addonName().trim(), request.extraBytes(), request.monthlyPrice(),
                        request.yearlyPrice(), request.displayOrder() == null ? 0 : request.displayOrder(),
                        request.active() == null || request.active(), adminId)
                .query(Long.class).single();
        StorageAddonResponse created = adminAddon(id);
        auditLogService.record(adminId, null, "STORAGE_ADDON_SAVED", "storage_addons", id, null, auditValues(created));
        return created;
    }

    /**
     * Admin edits a catalog add-on (the code never changes; null displayOrder/active keep the current value). The new
     * prices apply to new requests only — periods already paid keep their locked price. 404 when unknown. Audited.
     */
    @Transactional
    public StorageAddonResponse update(Long adminId, Long addonId, StorageAddonRequest request) {
        StorageAddonResponse before = adminAddon(addonId);
        jdbc.sql("""
                        update subscription.storage_addons
                        set addon_name = ?, extra_bytes = ?, monthly_price = ?, yearly_price = ?,
                            display_order = coalesce(?, display_order), is_active = coalesce(?, is_active)
                        where id = ?
                        """)
                .params(request.addonName().trim(), request.extraBytes(), request.monthlyPrice(), request.yearlyPrice(),
                        request.displayOrder(), request.active(), addonId)
                .update();
        StorageAddonResponse after = adminAddon(addonId);
        auditLogService.record(adminId, null, "STORAGE_ADDON_SAVED", "storage_addons", addonId, auditValues(before),
                auditValues(after));
        return after;
    }

    // ----- public / teacher -----

    /** Add-ons on sale, in display order (pricing page). */
    @Transactional(readOnly = true)
    public List<PublicStorageAddonResponse> publicAddons() {
        return jdbc.sql("""
                        select addon_code, addon_name, extra_bytes, monthly_price, yearly_price
                        from subscription.storage_addons where is_active order by display_order, id
                        """)
                .query((rs, i) -> new PublicStorageAddonResponse(rs.getString("addon_code"), rs.getString("addon_name"),
                        rs.getLong("extra_bytes"), rs.getLong("monthly_price"), rs.getLong("yearly_price")))
                .list();
    }

    /** The teacher's add-ons for the billing page: active ones plus those ended within 90 days, newest first, max 20. */
    @Transactional(readOnly = true)
    public List<TeacherStorageAddonResponse> teacherAddons(Long teacherId) {
        return teacherAddonRows(teacherId, """
                and t.addon_status <> 'CANCELLED' and t.period_end > now() - interval '90 days'
                order by t.created_at desc limit 20
                """);
    }

    /** The teacher's add-ons in force right now (ACTIVE and not past their end — no need to wait for the daily job). */
    @Transactional(readOnly = true)
    public List<TeacherStorageAddonResponse> activeAddons(Long teacherId) {
        return teacherAddonRows(teacherId, "and t.addon_status = 'ACTIVE' and t.period_end > now() order by t.period_end");
    }

    /** Extra bytes granted by the teacher's add-ons in force right now (0 when none). */
    @Transactional(readOnly = true)
    public long activeExtraBytes(Long teacherId) {
        return jdbc.sql("""
                        select coalesce(sum(extra_bytes), 0) from subscription.teacher_storage_addons
                        where teacher_id = ? and addon_status = 'ACTIVE' and period_end > now()
                        """).param(teacherId).query(Long.class).single();
    }

    /**
     * Add-ons on sale with the caller's price. On a paid plan ({@code planPeriodEnd} not null) the add-on ends with the
     * plan period and is priced for the remaining days ({@code priceUntilPlanEnd} null when less than 1 day is left).
     *
     * @param planCycle cycle of the paid plan (null = MONTHLY); ignored on the Free plan
     */
    @Transactional(readOnly = true)
    public List<StorageAddonOfferResponse> offers(Long teacherId, Instant planPeriodEnd, String planCycle) {
        Instant now = Instant.now();
        String cycle = planCycle == null ? "MONTHLY" : planCycle;
        return jdbc.sql("""
                        select addon_code, addon_name, extra_bytes, monthly_price, yearly_price
                        from subscription.storage_addons where is_active order by display_order, id
                        """)
                .query((rs, i) -> {
                    long monthly = rs.getLong("monthly_price");
                    long yearly = rs.getLong("yearly_price");
                    Long prorated = null;
                    if (planPeriodEnd != null) {
                        long price = proratedPrice("YEARLY".equals(cycle) ? yearly : monthly, now, planPeriodEnd, cycle,
                                properties.zoneId());
                        prorated = price < 0 ? null : price;
                    }
                    return new StorageAddonOfferResponse(rs.getString("addon_code"), rs.getString("addon_name"),
                            rs.getLong("extra_bytes"), monthly, yearly, prorated, planPeriodEnd);
                })
                .list();
    }

    // ----- prices -----

    /**
     * Catalog row (id, addon_code, addon_name, extra_bytes, monthly_price, yearly_price, is_active) by code; 404 when
     * unknown, or when {@code mustBeActive} and the add-on is no longer on sale.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> addonByCode(String code, boolean mustBeActive) {
        return jdbc.sql("""
                        select id, addon_code, addon_name, extra_bytes, monthly_price, yearly_price, is_active
                        from subscription.storage_addons where addon_code = ?
                        """).param(code).query().listOfRows().stream().findFirst()
                .filter(row -> !mustBeActive || Boolean.TRUE.equals(row.get("is_active")))
                .orElseThrow(() -> ApiException.notFound("gói dung lượng"));
    }

    /** Catalog row of an add-on by id (any status); 404 when unknown. */
    @Transactional(readOnly = true)
    public Map<String, Object> addonById(Long addonId) {
        return jdbc.sql("""
                        select id, addon_code, addon_name, extra_bytes, monthly_price, yearly_price, is_active
                        from subscription.storage_addons where id = ?
                        """).param(addonId).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("gói dung lượng"));
    }

    /** Current full-cycle catalog price (VND) of an add-on row for MONTHLY or YEARLY. */
    public static long fullPrice(Map<String, Object> addon, String cycle) {
        return ((Number) addon.get("YEARLY".equals(cycle) ? "yearly_price" : "monthly_price")).longValue();
    }

    /**
     * Price of an add-on bought in the middle of a paid plan period, ending with that period:
     * {@code ceilTo1000(fullPrice × secondsLeft / secondsOfCycle)}, kept within [1 000 đ, fullPrice]. The cycle length
     * is measured backwards from {@code periodEnd} in the app time zone (a month ending 31/03 lasts 28–31 days).
     *
     * @param cycle MONTHLY or YEARLY (null = MONTHLY)
     * @return the price in VND, or -1 when less than one day is left (the add-on cannot be bought until the plan is renewed)
     */
    public static long proratedPrice(long fullPrice, Instant now, Instant periodEnd, String cycle, ZoneId zone) {
        long secondsLeft = Duration.between(now, periodEnd).getSeconds();
        if (secondsLeft < SECONDS_PER_DAY) {
            return -1;
        }
        ZonedDateTime end = periodEnd.atZone(zone);
        Instant cycleStart = ("YEARLY".equals(cycle) ? end.minusYears(1) : end.minusMonths(1)).toInstant();
        long cycleSeconds = Duration.between(cycleStart, periodEnd).getSeconds();
        long raw = Math.ceilDiv(Math.multiplyExact(fullPrice, secondsLeft), cycleSeconds);
        long rounded = Math.ceilDiv(raw, PRICE_STEP) * PRICE_STEP;
        return Math.min(fullPrice, Math.max(PRICE_STEP, rounded));
    }

    // ----- activation (called by SubscriptionBillingService inside the confirming transaction) -----

    /**
     * Creates the teacher's add-on from a confirmed purchase line (add-on, extra bytes, cycle and full-cycle price are
     * taken from the line) and returns its id.
     */
    @Transactional
    public Long activatePurchase(Map<String, Object> line, Long teacherId, Instant start, Instant end) {
        return jdbc.sql("""
                        insert into subscription.teacher_storage_addons
                          (teacher_id, addon_id, extra_bytes, billing_cycle, locked_price_amount, addon_status, period_start, period_end)
                        values (?, ?, ?, ?, ?, 'ACTIVE', ?, ?) returning id
                        """)
                .params(teacherId, line.get("addon_id"), line.get("extra_bytes"), line.get("billing_cycle"),
                        line.get("full_cycle_price"), Timestamp.from(start), Timestamp.from(end))
                .query(Long.class).single();
    }

    /**
     * Extends an add-on to {@code newEnd} (never shortens it) with the cycle and price of the renewal; an expired add-on
     * becomes ACTIVE again from now, and the renewal reminder is re-armed.
     */
    @Transactional
    public void extendAddon(Long teacherAddonId, Instant newEnd, String cycle, long fullCyclePrice) {
        jdbc.sql("""
                        update subscription.teacher_storage_addons
                        set period_start = case when addon_status <> 'ACTIVE' or period_end <= now() then now() else period_start end,
                            period_end = greatest(period_end, ?), billing_cycle = ?, locked_price_amount = ?,
                            addon_status = 'ACTIVE', renewal_reminder_sent_at = null
                        where id = ?
                        """).params(Timestamp.from(newEnd), cycle, fullCyclePrice, teacherAddonId).update();
    }

    // ----- daily job steps (each runs in its own transaction from SubscriptionBillingService.daily) -----

    /** Marks add-ons past their end as EXPIRED and notifies the teacher in-app; data is kept. */
    @Transactional
    public int expireEndedAddons() {
        List<Long> teacherIds = jdbc.sql("""
                        update subscription.teacher_storage_addons set addon_status = 'EXPIRED'
                        where addon_status = 'ACTIVE' and period_end <= now()
                        returning teacher_id
                        """).query(Long.class).list();
        for (Long teacherId : teacherIds) {
            notificationService.notify(teacherId, "STORAGE_ADDON_EXPIRED", "Dung lượng mua thêm đã hết hạn",
                    "Dữ liệu vẫn được giữ nguyên; nếu đang vượt dung lượng, bạn chỉ chưa tải thêm tệp được.", "/app/billing");
        }
        return teacherIds.size();
    }

    /**
     * Reminds (in-app + email) once per period about add-ons ending within 7 days — only for teachers without a paid
     * plan period (on a paid plan the add-on is renewed with the plan, which has its own reminder).
     */
    @Transactional
    public int sendAddonRenewalReminders() {
        List<Map<String, Object>> due = jdbc.sql("""
                        select t.id, t.teacher_id, t.period_end, a.addon_name
                        from subscription.teacher_storage_addons t
                        join subscription.storage_addons a on a.id = t.addon_id
                        where t.addon_status = 'ACTIVE' and t.renewal_reminder_sent_at is null
                          and t.period_end > now() and t.period_end <= ?
                          and not exists (select 1 from subscription.teacher_subscriptions s
                                          where s.teacher_id = t.teacher_id and s.subscription_status = 'ACTIVE'
                                            and s.current_period_end is not null)
                        """).param(Timestamp.from(Instant.now().plus(RENEWAL_REMINDER_DAYS, ChronoUnit.DAYS)))
                .query().listOfRows();
        for (Map<String, Object> row : due) {
            Long teacherId = ((Number) row.get("teacher_id")).longValue();
            String date = DAY.format(((Timestamp) row.get("period_end")).toInstant().atZone(properties.zoneId()));
            String title = "Dung lượng " + row.get("addon_name") + " hết hạn ngày " + date;
            String body = "Gia hạn trước ngày " + date + " để giữ dung lượng mua thêm. Sau ngày này dữ liệu vẫn được giữ "
                    + "nguyên, nhưng nếu vượt dung lượng bạn sẽ chưa tải thêm tệp được.";
            notificationService.notify(teacherId, "STORAGE_ADDON_RENEWAL_REMINDER", title, body, "/app/billing");
            emailService.queue(emailOf(teacherId), teacherId, "STORAGE_ADDON_RENEWAL_REMINDER", title, title, "Gia hạn ngay",
                    "/app/billing", body);
            jdbc.sql("update subscription.teacher_storage_addons set renewal_reminder_sent_at = now() where id = ?")
                    .param(row.get("id")).update();
        }
        return due.size();
    }

    // ----- helpers -----

    /** Admin view of one catalog add-on; 404 when unknown. */
    private StorageAddonResponse adminAddon(Long addonId) {
        return adminAddons().stream().filter(a -> a.id().equals(addonId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("gói dung lượng"));
    }

    /** Audit snapshot of a catalog add-on. */
    private static Map<String, Object> auditValues(StorageAddonResponse addon) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("code", addon.addonCode());
        values.put("name", addon.addonName());
        values.put("extraBytes", addon.extraBytes());
        values.put("monthlyPrice", addon.monthlyPrice());
        values.put("yearlyPrice", addon.yearlyPrice());
        values.put("displayOrder", addon.displayOrder());
        values.put("active", addon.active());
        return values;
    }

    /** Teacher add-on rows of one teacher; {@code tail} adds filters, order and limit. */
    private List<TeacherStorageAddonResponse> teacherAddonRows(Long teacherId, String tail) {
        boolean paidPlan = jdbc.sql("""
                        select count(*) from subscription.teacher_subscriptions
                        where teacher_id = ? and subscription_status = 'ACTIVE' and current_period_end > now()
                        """).param(teacherId).query(Long.class).single() > 0;
        return jdbc.sql("""
                        select t.id, a.addon_code, a.addon_name, t.extra_bytes, t.billing_cycle, t.locked_price_amount,
                               t.period_start, t.period_end, t.addon_status, a.monthly_price, a.yearly_price
                        from subscription.teacher_storage_addons t
                        join subscription.storage_addons a on a.id = t.addon_id
                        where t.teacher_id = ?
                        """ + tail)
                .param(teacherId)
                .query((rs, i) -> teacherAddon(rs, paidPlan))
                .list();
    }

    /** Maps a teacher add-on row; an ACTIVE add-on past its end is reported as EXPIRED. */
    private static TeacherStorageAddonResponse teacherAddon(ResultSet rs, boolean paidPlan) throws SQLException {
        Instant end = rs.getTimestamp("period_end").toInstant();
        String status = rs.getString("addon_status");
        if ("ACTIVE".equals(status) && !end.isAfter(Instant.now())) {
            status = "EXPIRED";
        }
        return new TeacherStorageAddonResponse(rs.getLong("id"), rs.getString("addon_code"), rs.getString("addon_name"),
                rs.getLong("extra_bytes"), rs.getString("billing_cycle"), rs.getLong("locked_price_amount"),
                rs.getTimestamp("period_start").toInstant(), end, status, paidPlan, rs.getLong("monthly_price"),
                rs.getLong("yearly_price"));
    }

    /** Email of a user, or null. */
    private String emailOf(Long userId) {
        return jdbc.sql("select email from identity.users where id = ?").param(userId).query(String.class).optional().orElse(null);
    }
}
