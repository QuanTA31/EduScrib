package org.example.be.service.subscription;

import lombok.RequiredArgsConstructor;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.service.audit.AuditLogService;
import org.example.be.service.notification.EmailService;
import org.example.be.service.notification.NotificationService;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceRequest;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PlanResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PublicPlanResponse;
import org.example.be.dto.subscription.SubscriptionDtos.TeacherPlanResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class SubscriptionService {

    /** Price changes must be announced at least this many days before they take effect. */
    public static final int PRICE_CHANGE_NOTICE_DAYS = 30;
    private static final int PRICE_REMINDER_DAYS_BEFORE = 7;
    /** Limit codes allowed by the subscription_plan_limits check constraint (baseline migration). */
    private static final List<String> LIMIT_CODES = List.of("MAX_ACTIVE_STUDENTS", "MAX_OPEN_CLASSES", "MAX_STORAGE_BYTES",
            "MAX_RECEIPTS_PER_MONTH", "MAX_REPORT_TEMPLATES", "MAX_REPORT_TEMPLATE_BYTES");

    /** Predicate (columns unqualified or via the alias in front) for a subscription row that is currently in effect. */
    private static final String EFFECTIVE = "subscription_status in ('TRIAL', 'ACTIVE') "
            + "and (current_period_end is null or current_period_end > now())";

    private final JdbcClient jdbc;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final EduscribProperties properties;
    private final AuditLogService auditLogService;

    /** Subscribes a new teacher to the default (Free) plan. */
    @Transactional
    public void assignDefaultPlan(Long teacherId) {
        jdbc.sql("""
                        insert into subscription.teacher_subscriptions
                          (teacher_id, plan_id, subscription_status, current_period_start)
                        select ?, id, 'ACTIVE', now() from subscription.subscription_plans where is_default_plan
                        """)
                .param(teacherId)
                .update();
    }

    /** Plans shown on the public pricing page, in display order. */
    @Transactional(readOnly = true)
    public List<PublicPlanResponse> publicPlans() {
        return jdbc.sql("""
                        select plan_code, plan_name, plan_description, monthly_price, yearly_price,
                               plan_limits::text as plan_limits, enabled_features::text as enabled_features
                        from subscription.public_subscription_plans_view order by display_order
                        """)
                .query((rs, i) -> new PublicPlanResponse(rs.getString("plan_code"), rs.getString("plan_name"),
                        rs.getString("plan_description"), (Long) rs.getObject("monthly_price"),
                        (Long) rs.getObject("yearly_price"), rs.getString("plan_limits"),
                        rs.getString("enabled_features")))
                .list();
    }

    /**
     * Teacher's effective plan (or the default plan) with limits and usage counters. A subscription whose paid period
     * has ended no longer counts, even before the daily job marks it expired; in that case {@code lapsedPlanName} and
     * {@code lapsedAt} describe the plan that ended within the last 30 days.
     */
    @Transactional(readOnly = true)
    public TeacherPlanResponse teacherPlan(Long teacherId) {
        Map<String, Object> plan = jdbc.sql("""
                        select s.plan_id, p.plan_code, p.plan_name, p.is_default_plan, s.billing_cycle, s.locked_price_amount,
                               s.current_period_end
                        from subscription.teacher_subscriptions s
                        join subscription.subscription_plans p on p.id = s.plan_id
                        where s.teacher_id = ? and s.%s
                        """.formatted(EFFECTIVE))
                .param(teacherId).query().listOfRows().stream().findFirst()
                .orElseGet(() -> jdbc.sql("""
                                select id as plan_id, plan_code, plan_name, is_default_plan, null as billing_cycle,
                                       null as locked_price_amount, null as current_period_end
                                from subscription.subscription_plans where is_default_plan
                                """).query().singleRow());
        Long planId = ((Number) plan.get("plan_id")).longValue();
        Map<String, Object> usage = jdbc.sql("select * from subscription.teacher_usage_counters_view where teacher_id = ?")
                .param(teacherId).query().singleRow();
        String lapsedPlanName = null;
        Instant lapsedAt = null;
        if (Boolean.TRUE.equals(plan.get("is_default_plan"))) {
            Map<String, Object> lapsed = jdbc.sql("""
                            select p.plan_name, s.current_period_end
                            from subscription.teacher_subscriptions s
                            join subscription.subscription_plans p on p.id = s.plan_id
                            where s.teacher_id = ? and not p.is_default_plan
                              and s.subscription_status in ('TRIAL', 'ACTIVE', 'EXPIRED')
                              and s.current_period_end <= now() and s.current_period_end > now() - interval '30 days'
                            order by s.current_period_end desc limit 1
                            """)
                    .param(teacherId).query().listOfRows().stream().findFirst().orElse(null);
            if (lapsed != null) {
                lapsedPlanName = (String) lapsed.get("plan_name");
                lapsedAt = ((Timestamp) lapsed.get("current_period_end")).toInstant();
            }
        }
        return new TeacherPlanResponse((String) plan.get("plan_code"), (String) plan.get("plan_name"),
                (String) plan.get("billing_cycle"), (Long) plan.get("locked_price_amount"),
                plan.get("current_period_end") == null ? null : ((Timestamp) plan.get("current_period_end")).toInstant(),
                limits(planId), usage, lapsedPlanName, lapsedAt);
    }

    /** Returns the limit value (null = unlimited) of the teacher's current plan. */
    @Transactional(readOnly = true)
    public Long limitFor(Long teacherId, String limitCode) {
        return jdbc.sql("""
                        select l.limit_value
                        from subscription.subscription_plan_limits l
                        where l.limit_code = ? and l.plan_id = coalesce(
                          (select plan_id from subscription.teacher_subscriptions
                           where teacher_id = ? and %s),
                          (select id from subscription.subscription_plans where is_default_plan))
                        """.formatted(EFFECTIVE))
                .params(limitCode, teacherId)
                .query(Long.class).optional().orElse(null);
    }

    // ----- admin -----

    /** All plans in display order with admin details. */
    @Transactional(readOnly = true)
    public List<PlanResponse> adminPlans() {
        return jdbc.sql("select id, plan_code, plan_name, plan_description, is_active from subscription.subscription_plans order by display_order")
                .query((rs, i) -> rs.getLong("id")).list().stream()
                .map(this::adminPlan).toList();
    }

    /** Admin view of one plan: info, subscriber count, limits, enabled features and price history. */
    private PlanResponse adminPlan(Long planId) {
        Map<String, Object> row = jdbc.sql("""
                        select p.plan_code, p.plan_name, p.plan_description, p.is_active,
                          (select count(*) from subscription.teacher_subscriptions s
                           where s.plan_id = p.id and s.%s) as subscriber_count
                        from subscription.subscription_plans p where p.id = ?
                        """.formatted(EFFECTIVE)).param(planId).query().singleRow();
        List<PlanPriceResponse> prices = jdbc.sql("""
                        select id, billing_cycle, price_amount, effective_from, announced_at, cancelled_at
                        from subscription.subscription_plan_prices where plan_id = ? order by effective_from desc
                        """)
                .param(planId)
                .query((rs, i) -> new PlanPriceResponse(rs.getLong("id"), rs.getString("billing_cycle"),
                        rs.getLong("price_amount"), rs.getTimestamp("effective_from").toInstant(),
                        rs.getTimestamp("announced_at") == null ? null : rs.getTimestamp("announced_at").toInstant(),
                        rs.getTimestamp("cancelled_at") != null))
                .list();
        List<String> features = jdbc.sql("select feature_code from subscription.subscription_plan_features where plan_id = ? and is_enabled order by feature_code")
                .param(planId).query(String.class).list();
        return new PlanResponse((String) row.get("plan_code"), (String) row.get("plan_name"),
                (String) row.get("plan_description"), (Boolean) row.get("is_active"),
                ((Number) row.get("subscriber_count")).longValue(), limits(planId), features, prices);
    }

    /**
     * Adds a new price version. The first price of a cycle takes effect immediately; any later change must be
     * announced >= 30 days ahead, and current subscribers keep their locked price until their period ends.
     */
    @Transactional
    public PlanResponse addPrice(Long adminUserId, String planCode, PlanPriceRequest request) {
        Long planId = planId(planCode);
        boolean hasPrice = jdbc.sql("select count(*) from subscription.subscription_plan_prices where plan_id = ? and billing_cycle = ? and cancelled_at is null")
                .params(planId, request.billingCycle()).query(Long.class).single() > 0;
        ZoneId zone = properties.zoneId();
        Instant now = Instant.now();
        Instant effectiveFrom;
        Instant announcedAt = null;
        if (!hasPrice) {
            effectiveFrom = now;
        } else {
            LocalDate earliest = LocalDate.now(zone).plusDays(PRICE_CHANGE_NOTICE_DAYS + 1L);
            if (request.effectiveFrom() == null || request.effectiveFrom().isBefore(earliest)) {
                throw ApiException.badRequest("Giá mới phải áp dụng từ ngày " + earliest.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
                        + " trở đi (thông báo trước ít nhất " + PRICE_CHANGE_NOTICE_DAYS + " ngày)");
            }
            effectiveFrom = request.effectiveFrom().atStartOfDay(zone).toInstant();
            announcedAt = now;
        }
        Long currentPrice = jdbc.sql("""
                        select price_amount from subscription.subscription_plan_prices
                        where plan_id = ? and billing_cycle = ? and cancelled_at is null and effective_from <= now()
                        order by effective_from desc limit 1
                        """)
                .params(planId, request.billingCycle()).query(Long.class).optional().orElse(null);
        Long priceId = jdbc.sql("""
                        insert into subscription.subscription_plan_prices
                          (plan_id, billing_cycle, price_amount, effective_from, announced_at, created_by_user_id)
                        values (?, ?, ?, ?, ?, ?) returning id
                        """)
                .params(planId, request.billingCycle(), request.priceAmount(),
                        java.sql.Timestamp.from(effectiveFrom), announcedAt == null ? null : java.sql.Timestamp.from(announcedAt),
                        adminUserId)
                .query(Long.class).single();
        Map<String, Object> oldValues = new LinkedHashMap<>();
        if (currentPrice != null) {
            oldValues.put("priceAmount", currentPrice);
        }
        Map<String, Object> newValues = new LinkedHashMap<>();
        newValues.put("plan", planCode);
        newValues.put("billingCycle", request.billingCycle());
        newValues.put("priceAmount", request.priceAmount());
        newValues.put("effectiveFrom", effectiveFrom.atZone(zone).toLocalDate().toString());
        auditLogService.record(adminUserId, null, "PLAN_PRICE_SCHEDULED", "subscription_plans", planId, oldValues, newValues);
        if (announcedAt != null) {
            announcePriceChange(priceId, planId, request, effectiveFrom);
        }
        return adminPlan(planId);
    }

    /** Records a price change notice for every subscriber and sends it in-app and by email. */
    private void announcePriceChange(Long priceId, Long planId, PlanPriceRequest request, Instant effectiveFrom) {
        String planName = jdbc.sql("select plan_name from subscription.subscription_plans where id = ?").param(planId).query(String.class).single();
        String date = DateTimeFormatter.ofPattern("dd/MM/yyyy").format(effectiveFrom.atZone(properties.zoneId()));
        String price = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN")).format(request.priceAmount()) + " đ";
        String cycle = "YEARLY".equals(request.billingCycle()) ? "năm" : "tháng";
        List<Long> teacherIds = jdbc.sql("select teacher_id from subscription.teacher_subscriptions where plan_id = ? and subscription_status in ('TRIAL', 'ACTIVE')")
                .param(planId).query(Long.class).list();
        for (Long teacherId : teacherIds) {
            jdbc.sql("insert into subscription.plan_price_change_notices (plan_price_id, teacher_id) values (?, ?) on conflict do nothing")
                    .params(priceId, teacherId).update();
            String body = "Từ ngày " + date + ", giá gói " + planName + " là " + price + "/" + cycle
                    + ". Kỳ bạn đã thanh toán vẫn giữ giá cũ đến hết kỳ.";
            notificationService.notify(teacherId, "PRICE_CHANGE_ANNOUNCED", "Thông báo thay đổi giá gói " + planName,
                    body, "/app/billing");
            emailService.queue(emailOf(teacherId), teacherId, "PRICE_CHANGE_NOTICE", "Thông báo thay đổi giá gói " + planName,
                    "Giá gói " + planName + " sẽ thay đổi", "Xem gói của tôi", "/app/billing", body,
                    "EduScrib sẽ nhắc lại bạn 7 ngày trước ngày áp dụng.");
        }
    }

    /** Daily: remind teachers 7 days before an announced price takes effect. */
    @Transactional
    public int sendPriceChangeReminders() {
        List<Map<String, Object>> due = jdbc.sql("""
                        select n.id, n.teacher_id, p.plan_name, pr.effective_from
                        from subscription.plan_price_change_notices n
                        join subscription.subscription_plan_prices pr on pr.id = n.plan_price_id and pr.cancelled_at is null
                        join subscription.subscription_plans p on p.id = pr.plan_id
                        where n.reminder_sent_at is null and pr.effective_from <= ? and pr.effective_from > now()
                        """)
                .param(java.sql.Timestamp.from(Instant.now().plus(PRICE_REMINDER_DAYS_BEFORE, ChronoUnit.DAYS)))
                .query().listOfRows();
        for (Map<String, Object> row : due) {
            String date = DateTimeFormatter.ofPattern("dd/MM/yyyy")
                    .format(((java.sql.Timestamp) row.get("effective_from")).toInstant().atZone(properties.zoneId()));
            Long teacherId = ((Number) row.get("teacher_id")).longValue();
            String title = "Nhắc: giá gói " + row.get("plan_name") + " thay đổi từ " + date;
            String body = "Giá mới áp dụng cho kỳ gia hạn bắt đầu từ ngày " + date + ".";
            notificationService.notify(teacherId, "PRICE_CHANGE_REMINDER", title, body, "/app/billing");
            emailService.queue(emailOf(teacherId), teacherId, "PRICE_CHANGE_REMINDER", title, title, "Xem gói của tôi",
                    "/app/billing", body);
            jdbc.sql("update subscription.plan_price_change_notices set reminder_sent_at = now() where id = ?")
                    .param(row.get("id")).update();
        }
        return due.size();
    }

    /**
     * Same as {@link #updateLimits(Long, String, Map)} with no acting admin (tests and bootstrap); the audit row, if
     * any, has a null actor.
     */
    @Transactional
    public PlanResponse updateLimits(String planCode, Map<String, Long> limits) {
        return updateLimits(null, planCode, limits);
    }

    /**
     * Inserts or updates the given limits of a plan (null value = unlimited); 400 for an unknown limit code or a
     * negative value. Records a {@code PLAN_LIMITS_CHANGED} audit row when at least one limit really changed.
     */
    @Transactional
    public PlanResponse updateLimits(Long adminUserId, String planCode, Map<String, Long> limits) {
        Long planId = planId(planCode);
        limits.forEach((code, value) -> {
            if (!LIMIT_CODES.contains(code)) {
                throw ApiException.badRequest("Mã giới hạn không hợp lệ: " + code);
            }
            if (value != null && value < 0) {
                throw ApiException.badRequest("Giới hạn không được âm");
            }
        });
        Map<String, Long> before = limits(planId);
        limits.forEach((code, value) -> jdbc.sql("""
                        insert into subscription.subscription_plan_limits (plan_id, limit_code, limit_value) values (?, ?, ?)
                        on conflict (plan_id, limit_code) do update set limit_value = excluded.limit_value, updated_at = now()
                        """)
                .params(planId, code, value).update());
        Map<String, Object> oldValues = new LinkedHashMap<>();
        Map<String, Object> newValues = new LinkedHashMap<>();
        oldValues.put("plan", planCode);
        newValues.put("plan", planCode);
        limits.forEach((code, value) -> {
            if (!before.containsKey(code) || !Objects.equals(before.get(code), value)) {
                oldValues.put(code, before.get(code));
                newValues.put(code, value);
            }
        });
        if (newValues.size() > 1) {
            auditLogService.record(adminUserId, null, "PLAN_LIMITS_CHANGED", "subscription_plans", planId, oldValues, newValues);
        }
        return adminPlan(planId);
    }

    /**
     * Replaces the enabled features of a plan; only UPPER_SNAKE codes are accepted. Records a
     * {@code PLAN_FEATURES_CHANGED} audit row when the enabled set really changed.
     */
    @Transactional
    public PlanResponse updateFeatures(Long adminUserId, String planCode, List<String> features) {
        Long planId = planId(planCode);
        List<String> before = jdbc.sql("select feature_code from subscription.subscription_plan_features where plan_id = ? and is_enabled order by feature_code")
                .param(planId).query(String.class).list();
        jdbc.sql("delete from subscription.subscription_plan_features where plan_id = ?").param(planId).update();
        features.stream().distinct().filter(code -> code.matches("[A-Z_]{3,50}")).forEach(code -> jdbc.sql(
                        "insert into subscription.subscription_plan_features (plan_id, feature_code) values (?, ?)")
                .params(planId, code).update());
        List<String> after = jdbc.sql("select feature_code from subscription.subscription_plan_features where plan_id = ? and is_enabled order by feature_code")
                .param(planId).query(String.class).list();
        if (!before.equals(after)) {
            Map<String, Object> oldValues = new LinkedHashMap<>();
            oldValues.put("plan", planCode);
            oldValues.put("features", before);
            Map<String, Object> newValues = new LinkedHashMap<>();
            newValues.put("plan", planCode);
            newValues.put("features", after);
            auditLogService.record(adminUserId, null, "PLAN_FEATURES_CHANGED", "subscription_plans", planId, oldValues, newValues);
        }
        return adminPlan(planId);
    }

    /** Whether the teacher's current plan includes a feature (e.g. PAYMENT_REMINDER_EMAIL). */
    @Transactional(readOnly = true)
    public boolean hasFeature(Long teacherId, String featureCode) {
        return jdbc.sql("""
                        select count(*) from subscription.subscription_plan_features f
                        where f.feature_code = ? and f.is_enabled and f.plan_id = coalesce(
                          (select plan_id from subscription.teacher_subscriptions
                           where teacher_id = ? and %s),
                          (select id from subscription.subscription_plans where is_default_plan))
                        """.formatted(EFFECTIVE))
                .params(featureCode, teacherId).query(Long.class).single() > 0;
    }

    /** Email of a user, or null. */
    private String emailOf(Long userId) {
        return jdbc.sql("select email from identity.users where id = ?").param(userId).query(String.class).optional().orElse(null);
    }

    /** Limit code → value of a plan (null value = unlimited). */
    private Map<String, Long> limits(Long planId) {
        Map<String, Long> result = new LinkedHashMap<>();
        jdbc.sql("select limit_code, limit_value from subscription.subscription_plan_limits where plan_id = ? order by limit_code")
                .param(planId)
                .query(rs -> {
                    result.put(rs.getString("limit_code"), (Long) rs.getObject("limit_value"));
                });
        return result;
    }

    /** Plan id by code; 404 when unknown. */
    private Long planId(String planCode) {
        return jdbc.sql("select id from subscription.subscription_plans where plan_code = ?")
                .param(planCode).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("gói " + planCode));
    }
}
