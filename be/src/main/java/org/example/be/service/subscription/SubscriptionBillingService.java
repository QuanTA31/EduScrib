package org.example.be.service.subscription;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.service.audit.AuditLogService;
import org.example.be.config.EduscribProperties;
import org.example.be.util.ExcelKit;
import org.example.be.exception.ApiException;
import org.example.be.service.payment.SystemPayosAccountService;
import org.example.be.service.scheduling.ScheduledJobLock;
import org.example.be.util.SecureTokens;
import org.example.be.service.notification.EmailService;
import org.example.be.service.notification.NotificationService;
import org.example.be.dto.subscription.SubscriptionDtos.BillingAccountResponse;
import org.example.be.dto.subscription.SubscriptionDtos.BillingResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PaymentAddonLineResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PaymentRequestResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PendingPlanPayment;
import org.example.be.dto.subscription.SubscriptionDtos.StorageAddonOfferResponse;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Teachers buy or renew a plan: pick plan + cycle → PENDING payment with a transfer reference and VietQR to the
 * EduScrib account → admin confirms → subscription activated (new plan) or extended (same plan, from the end of
 * the paid period, so a renewal never loses days). The price is the one in force when the covered period starts,
 * and it is locked for that period.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionBillingService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int RENEWAL_REMINDER_DAYS = 7;
    private static final String MAX_STORAGE_BYTES = "MAX_STORAGE_BYTES";
    private static final String STORAGE_ADDON = "STORAGE_ADDON";

    private final JdbcClient jdbc;
    private final SubscriptionService subscriptionService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final AuditLogService auditLogService;
    private final EduscribProperties properties;
    private final ScheduledJobLock jobLock;
    private final TransactionTemplate transactions;
    private final ApplicationEventPublisher events;
    private final StorageAddonService storageAddonService;
    private final BillingAccountService billingAccountService;
    private final SystemPayosAccountService systemPayos;

    /**
     * Billing page data: current plan, available plans, the teacher's payment history, EduScrib's bank account,
     * whether plans can be paid through PayOS, the storage add-ons on sale (priced to the end of the paid period on a
     * paid plan; none when the plan has unlimited storage) and the teacher's own add-ons.
     */
    @Transactional(readOnly = true)
    public BillingResponse billing(Long teacherId) {
        Map<String, Object> current = jdbc.sql("""
                        select current_period_end, billing_cycle, subscription_status from subscription.teacher_subscriptions
                        where teacher_id = ? and subscription_status in ('TRIAL', 'ACTIVE')
                        """).param(teacherId).query().listOfRows().stream().findFirst().orElse(Map.of());
        Instant periodEnd = paidPeriodEnd(current);
        List<StorageAddonOfferResponse> offers = subscriptionService.limitFor(teacherId, MAX_STORAGE_BYTES) == null
                ? List.of()
                : storageAddonService.offers(teacherId, periodEnd, periodEnd == null ? null : (String) current.get("billing_cycle"));
        return new BillingResponse(subscriptionService.teacherPlan(teacherId), subscriptionService.publicPlans(),
                payments("where s.teacher_id = ?", teacherId), billingAccount(), systemPayos.configured(),
                offers, storageAddonService.teacherAddons(teacherId));
    }

    /** Plan purchase/renewal that also renews every storage add-on in force (see the 4-argument overload). */
    @Transactional
    public PaymentRequestResponse requestPlan(Long teacherId, String planCode, String billingCycle) {
        return requestPlan(teacherId, planCode, billingCycle, null);
    }

    /**
     * Creates a pending payment for a paid plan and cycle; the period starts after the current paid period when
     * renewing the same plan, the price is locked at that date, and only one pending request is allowed. Storage
     * add-ons are renewed together with the plan: each chosen add-on adds its current full-cycle catalog price to the
     * amount and, on confirmation, is extended to the end of the new plan period. Add-ons already paid up to (or past)
     * the new period end, and every add-on when the target plan has unlimited storage, are not charged.
     *
     * @param storageAddonIds the teacher's add-ons to renew (null = every add-on in force that ends before the new
     *                        period end, empty = none); 404 when one does not belong to the teacher or is not in force;
     *                        400 when one needs no renewal (already paid past the new period end, or unlimited storage)
     */
    @Transactional
    public PaymentRequestResponse requestPlan(Long teacherId, String planCode, String billingCycle, List<Long> storageAddonIds) {
        Map<String, Object> plan = jdbc.sql("select id, plan_name, is_default_plan, is_active from subscription.subscription_plans where plan_code = ?")
                .param(planCode).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("gói " + planCode));
        if (Boolean.TRUE.equals(plan.get("is_default_plan")) || !Boolean.TRUE.equals(plan.get("is_active"))) {
            throw ApiException.badRequest("Gói này không cần thanh toán");
        }
        ensureNoPendingRequest(teacherId);
        Map<String, Object> current = currentSubscription(teacherId);
        Long planId = ((Number) plan.get("id")).longValue();
        Instant start = coveredStart(current, planId);
        Instant end = plusCycle(start, billingCycle);
        Map<String, Object> price = priceAt(planId, billingCycle, start);
        List<Map<String, Object>> renewals = addonsToRenewWithPlan(teacherId, planId, storageAddonIds, end);
        long amount = ((Number) price.get("price_amount")).longValue();
        for (Map<String, Object> addon : renewals) {
            amount += StorageAddonService.fullPrice(addon, billingCycle);
        }
        Long paymentId = insertPayment(current.get("id"), amount, start, end, planId, billingCycle, price.get("id"),
                teacherId, "PLAN");
        for (Map<String, Object> addon : renewals) {
            long full = StorageAddonService.fullPrice(addon, billingCycle);
            insertAddonLine(paymentId, addon.get("addon_id"), addon.get("id"), "RENEW_WITH_PLAN", addon.get("extra_bytes"),
                    billingCycle, full, full);
        }
        return payments("where p.id = ?", paymentId).getFirst();
    }

    /**
     * Creates a pending STORAGE_ADDON payment for an add-on on sale. On a paid plan period the add-on ends with that
     * period and costs the prorated price of the plan's cycle; on the Free plan it has its own cycle (required) and
     * costs the full price. 404 when the add-on is unknown or not on sale; 400 when a request is already pending, the
     * plan has unlimited storage, no cycle is given on Free, or less than 1 day of the paid period is left.
     */
    @Transactional
    public PaymentRequestResponse requestStorageAddon(Long teacherId, String addonCode, String billingCycle) {
        Map<String, Object> addon = storageAddonService.addonByCode(addonCode, true);
        ensureNoPendingRequest(teacherId);
        if (subscriptionService.limitFor(teacherId, MAX_STORAGE_BYTES) == null) {
            throw ApiException.badRequest("Gói hiện tại không giới hạn dung lượng");
        }
        Map<String, Object> current = currentSubscription(teacherId);
        Instant now = Instant.now();
        Instant periodEnd = paidPeriodEnd(current);
        String cycle;
        String lineType;
        long full;
        long amount;
        Instant end;
        if (periodEnd != null) {
            cycle = current.get("billing_cycle") == null ? "MONTHLY" : (String) current.get("billing_cycle");
            full = StorageAddonService.fullPrice(addon, cycle);
            amount = StorageAddonService.proratedPrice(full, now, periodEnd, cycle, properties.zoneId());
            if (amount < 0) {
                throw ApiException.badRequest("Gói hiện tại còn dưới 1 ngày. Hãy gia hạn gói, dung lượng mua thêm sẽ được gia hạn cùng gói.");
            }
            lineType = "PURCHASE_UNTIL_PLAN_END";
            end = periodEnd;
        } else {
            if (billingCycle == null) {
                throw ApiException.badRequest("Chọn chu kỳ thanh toán (tháng hoặc năm)");
            }
            cycle = billingCycle;
            full = StorageAddonService.fullPrice(addon, cycle);
            amount = full;
            lineType = "PURCHASE_OWN_CYCLE";
            end = plusCycle(now, cycle);
        }
        Long paymentId = insertPayment(current.get("id"), amount, now, end, null, cycle, null, teacherId, "STORAGE_ADDON");
        insertAddonLine(paymentId, addon.get("id"), null, lineType, addon.get("extra_bytes"), cycle, full, amount);
        return payments("where p.id = ?", paymentId).getFirst();
    }

    /**
     * Creates a pending payment renewing one of the teacher's add-ons for its own cycle — only on the Free plan (on a
     * paid plan add-ons are renewed with the plan). The new period follows the current one. 404 when the add-on is not
     * the teacher's; 400 on a paid plan, when the add-on has ended, or when a request is already pending.
     */
    @Transactional
    public PaymentRequestResponse requestStorageAddonRenewal(Long teacherId, Long teacherAddonId, String billingCycle) {
        Map<String, Object> owned = jdbc.sql("""
                        select id, addon_id, extra_bytes, addon_status, period_end from subscription.teacher_storage_addons
                        where id = ? and teacher_id = ?
                        """).params(teacherAddonId, teacherId).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("gói dung lượng"));
        Map<String, Object> current = currentSubscription(teacherId);
        if (paidPeriodEnd(current) != null) {
            throw ApiException.badRequest("Dung lượng mua thêm được gia hạn cùng gói hiện tại — hãy gia hạn gói");
        }
        Instant now = Instant.now();
        Instant addonEnd = ((Timestamp) owned.get("period_end")).toInstant();
        if (!"ACTIVE".equals(owned.get("addon_status")) || !addonEnd.isAfter(now)) {
            throw ApiException.badRequest("Gói dung lượng đã hết hạn, hãy mua gói mới");
        }
        ensureNoPendingRequest(teacherId);
        Map<String, Object> addon = storageAddonService.addonById(((Number) owned.get("addon_id")).longValue());
        long full = StorageAddonService.fullPrice(addon, billingCycle);
        Instant start = addonEnd.isAfter(now) ? addonEnd : now;
        Instant end = plusCycle(start, billingCycle);
        Long paymentId = insertPayment(current.get("id"), full, start, end, null, billingCycle, null, teacherId, "STORAGE_ADDON");
        insertAddonLine(paymentId, owned.get("addon_id"), teacherAddonId, "RENEW_OWN_CYCLE", owned.get("extra_bytes"),
                billingCycle, full, full);
        return payments("where p.id = ?", paymentId).getFirst();
    }

    /**
     * Marks the teacher's own pending request as cancelled (FAILED with a note); 404 otherwise. Publishes
     * {@link SubscriptionPaymentClosedEvent} so an open PayOS link is cancelled.
     */
    @Transactional
    public void cancelRequest(Long teacherId, Long paymentId) {
        int updated = jdbc.sql("""
                        update subscription.subscription_payments p set payment_status = 'FAILED', admin_note = 'Giáo viên huỷ yêu cầu'
                        from subscription.teacher_subscriptions s
                        where s.id = p.subscription_id and s.teacher_id = ? and p.id = ? and p.payment_status = 'PENDING'
                        """).params(teacherId, paymentId).update();
        if (updated == 0) {
            throw ApiException.notFound("yêu cầu thanh toán");
        }
        events.publishEvent(new SubscriptionPaymentClosedEvent(paymentId));
    }

    // ----- PayOS (automatic confirmation) -----

    /**
     * The teacher's own pending plan or storage add-on payment (for opening a PayOS link); empty when not theirs or not
     * pending. For an add-on payment planName carries the payment description ("Dung lượng Thêm 5 GB · …").
     * Row-locked (for update) so concurrent PayOS link requests for the same payment are serialized.
     */
    @Transactional
    public Optional<PendingPlanPayment> pendingPaymentForTeacher(Long teacherId, Long paymentId) {
        return jdbc.sql("""
                        select p.id, p.amount, p.transfer_reference, pl.plan_name, p.billing_cycle
                        from subscription.subscription_payments p
                        join subscription.teacher_subscriptions s on s.id = p.subscription_id
                        left join subscription.subscription_plans pl on pl.id = p.requested_plan_id
                        where p.id = ? and s.teacher_id = ? and p.payment_status = 'PENDING'
                        for update of p
                        """).params(paymentId, teacherId)
                .query((rs, i) -> new PendingPlanPayment(rs.getLong("id"), rs.getLong("amount"),
                        rs.getString("transfer_reference"), rs.getString("plan_name"), rs.getString("billing_cycle")))
                .optional()
                .map(p -> p.planName() != null ? p : new PendingPlanPayment(p.id(), p.amount(), p.transferReference(),
                        paymentTitle(p.id()).orElse("Dung lượng mua thêm"), p.billingCycle()));
    }

    /**
     * Description of a payment for the PayOS result page — "Gói Pro · theo tháng" or "Dung lượng Thêm 5 GB · đến
     * dd/MM/yyyy"; empty when unknown.
     */
    @Transactional(readOnly = true)
    public Optional<String> paymentTitle(Long paymentId) {
        return payments("where p.id = ?", paymentId).stream().findFirst().map(PaymentRequestResponse::description);
    }

    /**
     * PayOS received at least the requested amount: activates or extends the plan like an admin confirmation
     * (payment_method PAYMENT_GATEWAY, no reviewer). The payment row is locked; returns false — never throws — when it
     * is no longer pending (cancelled, rejected or already confirmed), so the caller can flag the money for review.
     *
     * @param amountReceived total VND received through PayOS for this request; any excess is written to admin_note
     */
    @Transactional
    public boolean confirmByGateway(Long paymentId, String transactionReference, long amountReceived) {
        Map<String, Object> row = jdbc.sql("select payment_status, amount from subscription.subscription_payments where id = ? for update")
                .param(paymentId).query().listOfRows().stream().findFirst().orElse(null);
        if (row == null || !"PENDING".equals(row.get("payment_status"))) {
            return false;
        }
        long amount = ((Number) row.get("amount")).longValue();
        String note = amountReceived > amount
                ? "PayOS: nhận " + amountReceived + " đ, thừa " + (amountReceived - amount) + " đ so với giá gói" : null;
        activate(null, paymentId, transactionReference, "PAYMENT_GATEWAY", note);
        return true;
    }

    /**
     * Appends a PayOS problem (partial payment, money after closing) to the request's admin note, keeping what the
     * admin or earlier notes wrote (column limited to 500 characters).
     */
    @Transactional
    public void noteGatewayIssue(Long paymentId, String note) {
        if (note == null || note.isBlank()) {
            return;
        }
        jdbc.sql("""
                        update subscription.subscription_payments
                        set admin_note = left(coalesce(admin_note || ' · ', '') || ?, 500) where id = ?
                        """).params(note, paymentId).update();
    }

    // ----- admin -----

    /** Plan payment requests for the admin (pending only or all). */
    @Transactional(readOnly = true)
    public List<PaymentRequestResponse> adminPayments(boolean pendingOnly) {
        return payments(pendingOnly ? "where p.payment_status = 'PENDING'" : "where true");
    }

    /**
     * Plan payments for the admin filtered by status (PENDING, CONFIRMED, FAILED, REFUNDED) and by the month the
     * request was created (any day of that month); newest first, at most 200.
     */
    @Transactional(readOnly = true)
    public List<PaymentRequestResponse> adminPayments(String status, java.time.LocalDate month) {
        String statusFilter = StringUtils.hasText(status) ? status.trim().toUpperCase(java.util.Locale.ROOT) : null;
        java.sql.Timestamp from = month == null ? null
                : Timestamp.from(month.withDayOfMonth(1).atStartOfDay(properties.zoneId()).toInstant());
        java.sql.Timestamp to = month == null ? null
                : Timestamp.from(month.withDayOfMonth(1).plusMonths(1).atStartOfDay(properties.zoneId()).toInstant());
        return payments("""
                        where (cast(? as varchar) is null or p.payment_status = ?)
                          and (cast(? as timestamptz) is null or (p.created_at >= ? and p.created_at < ?))
                        """, statusFilter, statusFilter, from, from, to);
    }

    /** Excel of the plan payments matching the same filters. */
    @Transactional(readOnly = true)
    public byte[] exportPayments(String status, java.time.LocalDate month) {
        java.time.format.DateTimeFormatter format = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
                .withZone(properties.zoneId());
        return ExcelKit.table("Thanh toán gói", List.of(
                new ExcelKit.Column<PaymentRequestResponse>("Mã chuyển khoản", 16, PaymentRequestResponse::transferReference),
                new ExcelKit.Column<PaymentRequestResponse>("Giáo viên", 26, PaymentRequestResponse::teacherName),
                new ExcelKit.Column<PaymentRequestResponse>("Email", 28, PaymentRequestResponse::teacherEmail),
                new ExcelKit.Column<PaymentRequestResponse>("Gói", 34, PaymentRequestResponse::description),
                new ExcelKit.Column<PaymentRequestResponse>("Chu kỳ", 10, PaymentRequestResponse::billingCycle),
                new ExcelKit.Column<PaymentRequestResponse>("Số tiền (đ)", 14, PaymentRequestResponse::amount),
                new ExcelKit.Column<PaymentRequestResponse>("Trạng thái", 14, PaymentRequestResponse::status),
                new ExcelKit.Column<PaymentRequestResponse>("Ngày yêu cầu", 18, p -> format.format(p.createdAt())),
                new ExcelKit.Column<PaymentRequestResponse>("Ngày xác nhận", 18,
                        p -> p.confirmedAt() == null ? null : format.format(p.confirmedAt())),
                new ExcelKit.Column<PaymentRequestResponse>("Mã giao dịch NH", 18, PaymentRequestResponse::transactionReference),
                new ExcelKit.Column<PaymentRequestResponse>("Ghi chú", 30, PaymentRequestResponse::adminNote)),
                adminPayments(status, month));
    }

    /**
     * Admin confirms the money: activate the requested plan, or extend the current period for a renewal. Publishes
     * {@link SubscriptionPaymentClosedEvent} so an open PayOS link is cancelled.
     */
    @Transactional
    public PaymentRequestResponse confirm(Long adminId, Long paymentId, String transactionReference) {
        activate(adminId, paymentId, transactionReference, null, null);
        events.publishEvent(new SubscriptionPaymentClosedEvent(paymentId));
        return payments("where p.id = ?", paymentId).getFirst();
    }

    /**
     * Activates the requested plan or extends the current period of a pending payment (or, for a STORAGE_ADDON
     * payment, activates/extends the add-on), notifies (in-app + email) and audits it. Add-ons renewed with the plan
     * are extended to the end of the new plan period; the subscription's locked price is the plan price only.
     *
     * @param reviewerId    admin who confirmed, or null when confirmed automatically by PayOS
     * @param paymentMethod new payment_method (PAYMENT_GATEWAY), or null to keep the requested one
     * @param adminNote     note to store, or null to keep the current note
     */
    private void activate(Long reviewerId, Long paymentId, String transactionReference, String paymentMethod, String adminNote) {
        Map<String, Object> payment = pendingPayment(paymentId);
        if (STORAGE_ADDON.equals(payment.get("payment_kind"))) {
            activateStorageAddon(payment, reviewerId, transactionReference, paymentMethod, adminNote);
            return;
        }
        Long teacherId = ((Number) payment.get("teacher_id")).longValue();
        Long planId = ((Number) payment.get("requested_plan_id")).longValue();
        String cycle = (String) payment.get("billing_cycle");
        Map<String, Object> current = currentSubscription(teacherId);
        Instant start = coveredStart(current, planId);
        Instant end = plusCycle(start, cycle);
        Long lockedPrice = jdbc.sql("select price_amount from subscription.subscription_plan_prices where id = ?")
                .param(payment.get("plan_price_id")).query(Long.class).single();
        Long subscriptionId;
        boolean renewal = planId.equals(((Number) current.get("plan_id")).longValue()) && current.get("current_period_end") != null;
        if (renewal) {
            subscriptionId = ((Number) current.get("id")).longValue();
            jdbc.sql("""
                            update subscription.teacher_subscriptions
                            set current_period_end = ?, locked_price_amount = ?, plan_price_id = ?, billing_cycle = ?,
                                renewal_reminder_sent_at = null
                            where id = ?
                            """).params(Timestamp.from(end), lockedPrice, payment.get("plan_price_id"), cycle, subscriptionId).update();
        } else {
            jdbc.sql("update subscription.teacher_subscriptions set subscription_status = 'CANCELLED' where id = ?")
                    .param(current.get("id")).update();
            subscriptionId = jdbc.sql("""
                            insert into subscription.teacher_subscriptions
                              (teacher_id, plan_id, plan_price_id, billing_cycle, locked_price_amount, subscription_status,
                               current_period_start, current_period_end)
                            values (?, ?, ?, ?, ?, 'ACTIVE', ?, ?) returning id
                            """)
                    .params(teacherId, planId, payment.get("plan_price_id"), cycle, lockedPrice,
                            Timestamp.from(start), Timestamp.from(end))
                    .query(Long.class).single();
        }
        List<Map<String, Object>> addonLines = addonLines(paymentId);
        for (Map<String, Object> line : addonLines) {
            if ("RENEW_WITH_PLAN".equals(line.get("line_type"))) {
                storageAddonService.extendAddon(((Number) line.get("teacher_addon_id")).longValue(), end, cycle,
                        ((Number) line.get("full_cycle_price")).longValue());
            }
        }
        jdbc.sql("""
                        update subscription.subscription_payments
                        set payment_status = 'CONFIRMED', confirmed_at = now(), reviewed_by_user_id = ?, subscription_id = ?,
                            covered_period_start = ?, covered_period_end = ?, transaction_reference = coalesce(?, transaction_reference),
                            payment_method = coalesce(?, payment_method), admin_note = coalesce(?, admin_note)
                        where id = ? and payment_status = 'PENDING'
                        """).params(reviewerId, subscriptionId, Timestamp.from(start), Timestamp.from(end),
                        blankToNull(transactionReference), paymentMethod, adminNote, paymentId).update();
        String planName = (String) payment.get("plan_name");
        String body = "Gói " + planName + (addonLines.isEmpty() ? "" : " (kèm dung lượng mua thêm)") + " có hiệu lực đến "
                + DAY.format(end.atZone(properties.zoneId())) + ". Cảm ơn bạn!";
        notificationService.notify(teacherId, "SUBSCRIPTION_ACTIVATED", renewal ? "Đã gia hạn gói " + planName : "Đã kích hoạt gói " + planName,
                body, "/app/billing");
        emailService.queue(emailOf(teacherId), teacherId, "SUBSCRIPTION_ACTIVATED",
                "EduScrib: " + (renewal ? "đã gia hạn gói " : "đã kích hoạt gói ") + planName,
                "Thanh toán đã được xác nhận", "Xem gói của tôi", "/app/billing", body);
        Map<String, Object> audit = new HashMap<>(Map.of("plan", planName, "amount", payment.get("amount"),
                "renewal", renewal, "via", reviewerId == null ? "PAYOS" : "ADMIN"));
        if (!addonLines.isEmpty()) {
            audit.put("storageAddons", addonLines.size());
        }
        auditLogService.record(reviewerId, teacherId, "SUBSCRIPTION_PAYMENT_CONFIRMED", "subscription_payments", paymentId,
                null, audit);
    }

    /**
     * Confirms a STORAGE_ADDON payment: a purchase creates the teacher's add-on (until the plan period end, or for its
     * own cycle from now) and links it to the payment line; an own-cycle renewal extends the add-on from the later of
     * now and its current end. Records the actual covered period, notifies (in-app + email) and audits.
     */
    private void activateStorageAddon(Map<String, Object> payment, Long reviewerId, String transactionReference,
                                      String paymentMethod, String adminNote) {
        Long paymentId = ((Number) payment.get("id")).longValue();
        Long teacherId = ((Number) payment.get("teacher_id")).longValue();
        String cycle = (String) payment.get("billing_cycle");
        Map<String, Object> line = addonLines(paymentId).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("gói dung lượng"));
        String lineType = (String) line.get("line_type");
        Instant now = Instant.now();
        Instant start;
        Instant end;
        if ("RENEW_OWN_CYCLE".equals(lineType)) {
            Long teacherAddonId = ((Number) line.get("teacher_addon_id")).longValue();
            Instant currentEnd = jdbc.sql("select period_end from subscription.teacher_storage_addons where id = ?")
                    .param(teacherAddonId).query(Timestamp.class).single().toInstant();
            start = currentEnd.isAfter(now) ? currentEnd : now;
            end = plusCycle(start, cycle);
            storageAddonService.extendAddon(teacherAddonId, end, cycle, ((Number) line.get("full_cycle_price")).longValue());
        } else {
            start = now;
            if ("PURCHASE_UNTIL_PLAN_END".equals(lineType)) {
                Instant coveredStart = ((Timestamp) payment.get("covered_period_start")).toInstant();
                Instant coveredEnd = ((Timestamp) payment.get("covered_period_end")).toInstant();
                end = coveredEnd.isAfter(now) ? coveredEnd : now.plus(Duration.between(coveredStart, coveredEnd));
            } else {
                end = plusCycle(now, cycle);
            }
            Long teacherAddonId = storageAddonService.activatePurchase(line, teacherId, start, end);
            jdbc.sql("update subscription.subscription_payment_addons set teacher_addon_id = ? where id = ?")
                    .params(teacherAddonId, line.get("id")).update();
        }
        jdbc.sql("""
                        update subscription.subscription_payments
                        set payment_status = 'CONFIRMED', confirmed_at = now(), reviewed_by_user_id = ?,
                            covered_period_start = ?, covered_period_end = ?, transaction_reference = coalesce(?, transaction_reference),
                            payment_method = coalesce(?, payment_method), admin_note = coalesce(?, admin_note)
                        where id = ?
                        """).params(reviewerId, Timestamp.from(start), Timestamp.from(end), blankToNull(transactionReference),
                        paymentMethod, adminNote, paymentId).update();
        String addonName = (String) line.get("addon_name");
        String body = addonName + " có hiệu lực đến " + DAY.format(end.atZone(properties.zoneId())) + ".";
        notificationService.notify(teacherId, "STORAGE_ADDON_ACTIVATED", "Đã kích hoạt dung lượng mua thêm", body, "/app/billing");
        emailService.queue(emailOf(teacherId), teacherId, "STORAGE_ADDON_ACTIVATED", "EduScrib: đã kích hoạt dung lượng mua thêm",
                "Thanh toán đã được xác nhận", "Xem gói của tôi", "/app/billing", body);
        Map<String, Object> audit = new HashMap<>(Map.of("addon", addonName, "amount", payment.get("amount"),
                "lineType", lineType, "via", reviewerId == null ? "PAYOS" : "ADMIN"));
        auditLogService.record(reviewerId, teacherId, "STORAGE_ADDON_PAYMENT_CONFIRMED", "subscription_payments", paymentId,
                null, audit);
    }

    /**
     * Rejects a pending payment with a reason (default: not received), notifies the teacher and audits it. Publishes
     * {@link SubscriptionPaymentClosedEvent} so an open PayOS link is cancelled.
     */
    @Transactional
    public PaymentRequestResponse reject(Long adminId, Long paymentId, String note) {
        Map<String, Object> payment = pendingPayment(paymentId);
        Long teacherId = ((Number) payment.get("teacher_id")).longValue();
        String reason = blankToNull(note) == null ? "Chưa nhận được thanh toán" : note.trim();
        jdbc.sql("update subscription.subscription_payments set payment_status = 'FAILED', reviewed_by_user_id = ?, admin_note = ? where id = ? and payment_status = 'PENDING'")
                .params(adminId, reason, paymentId).update();
        notificationService.notify(teacherId, "SUBSCRIPTION_PAYMENT_REJECTED", "Yêu cầu thanh toán chưa được xác nhận",
                reason, "/app/billing");
        auditLogService.record(adminId, teacherId, "SUBSCRIPTION_PAYMENT_REJECTED", "subscription_payments", paymentId,
                null, Map.of("reason", reason));
        events.publishEvent(new SubscriptionPaymentClosedEvent(paymentId));
        return payments("where p.id = ?", paymentId).getFirst();
    }

    // ----- daily job: reminders and expiry -----

    /**
     * Daily job at 07:30 (Vietnam time): renewal reminders and moving expired subscriptions back to Free, then storage
     * add-on reminders (Free plan only) and add-on expiry — each step in its own transaction (a direct self-call would
     * skip {@code @Transactional}).
     */
    @Scheduled(cron = "0 30 7 * * *", zone = "Asia/Ho_Chi_Minh")
    public void daily() {
        jobLock.runExclusively("subscription-daily", () -> {
            Integer reminded = transactions.execute(status -> sendRenewalReminders());
            Integer expired = transactions.execute(status -> expireEndedSubscriptions());
            Integer addonsReminded = transactions.execute(status -> storageAddonService.sendAddonRenewalReminders());
            Integer addonsExpired = transactions.execute(status -> storageAddonService.expireEndedAddons());
            if (reminded + expired + addonsReminded + addonsExpired > 0) {
                log.info("Subscriptions: {} renewal reminders, {} expired; storage add-ons: {} reminders, {} expired",
                        reminded, expired, addonsReminded, addonsExpired);
            }
        });
    }

    /**
     * Runs only the expiry step once when the application is ready, so lapsed paid plans are moved back to Free (and the
     * teacher notified) without waiting for the 07:30 job. Failures are only logged so a transient DB error never blocks
     * startup; the daily job remains the safety net.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void expireOnStartup() {
        try {
            jobLock.runExclusively("subscription-daily", () -> {
                Integer expired = transactions.execute(status -> expireEndedSubscriptions());
                if (expired != null && expired > 0) {
                    log.info("Subscriptions: {} expired at startup", expired);
                }
            });
        } catch (RuntimeException e) {
            log.warn("Subscriptions: startup expiry failed, the 07:30 job will retry", e);
        }
    }

    /** Notifies (in-app + email) subscriptions ending within the reminder window, once per period. */
    @Transactional
    public int sendRenewalReminders() {
        List<Map<String, Object>> due = jdbc.sql("""
                        select s.id, s.teacher_id, s.current_period_end, p.plan_name
                        from subscription.teacher_subscriptions s join subscription.subscription_plans p on p.id = s.plan_id
                        where s.subscription_status in ('TRIAL', 'ACTIVE') and s.current_period_end is not null
                          and s.renewal_reminder_sent_at is null
                          and s.current_period_end > now() and s.current_period_end <= ?
                        """).param(Timestamp.from(Instant.now().plus(RENEWAL_REMINDER_DAYS, ChronoUnit.DAYS))).query().listOfRows();
        for (Map<String, Object> row : due) {
            Long teacherId = ((Number) row.get("teacher_id")).longValue();
            String date = DAY.format(((Timestamp) row.get("current_period_end")).toInstant().atZone(properties.zoneId()));
            String title = "Gói " + row.get("plan_name") + " hết hạn ngày " + date;
            String body = "Gia hạn trước ngày " + date + " để tiếp tục dùng đầy đủ tính năng. Sau ngày này tài khoản chuyển về gói Free.";
            notificationService.notify(teacherId, "SUBSCRIPTION_RENEWAL_REMINDER", title, body, "/app/billing");
            emailService.queue(emailOf(teacherId), teacherId, "SUBSCRIPTION_RENEWAL_REMINDER", title, title, "Gia hạn ngay",
                    "/app/billing", body);
            jdbc.sql("update subscription.teacher_subscriptions set renewal_reminder_sent_at = now() where id = ?").param(row.get("id")).update();
        }
        return due.size();
    }

    /** Ended paid periods fall back to the free plan (data is kept; limits apply to new records). */
    @Transactional
    public int expireEndedSubscriptions() {
        List<Long> teacherIds = jdbc.sql("""
                        update subscription.teacher_subscriptions set subscription_status = 'EXPIRED'
                        where subscription_status in ('TRIAL', 'ACTIVE') and current_period_end is not null and current_period_end <= now()
                        returning teacher_id
                        """).query(Long.class).list();
        for (Long teacherId : teacherIds) {
            subscriptionService.assignDefaultPlan(teacherId);
            notificationService.notify(teacherId, "SUBSCRIPTION_EXPIRED", "Gói trả phí đã hết hạn",
                    "Tài khoản đã chuyển về gói Free. Dữ liệu vẫn được giữ nguyên; gia hạn để mở lại đầy đủ tính năng.", "/app/billing");
        }
        return teacherIds.size();
    }

    // ----- helpers -----

    /**
     * The teacher's active subscription row (id, plan_id, current_period_end, billing_cycle, subscription_status); error
     * when none exists.
     */
    private Map<String, Object> currentSubscription(Long teacherId) {
        return jdbc.sql("""
                        select id, plan_id, current_period_end, billing_cycle, subscription_status
                        from subscription.teacher_subscriptions
                        where teacher_id = ? and subscription_status in ('TRIAL', 'ACTIVE')
                        """).param(teacherId).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.badRequest("Tài khoản chưa có gói, vui lòng liên hệ quản trị viên"));
    }

    /**
     * End of the paid plan period still running, or null on the Free plan (no period), when the period has ended, or
     * on a TRIAL (a trial falls back to Free, so add-ons bought during it get their own monthly/yearly period).
     */
    private static Instant paidPeriodEnd(Map<String, Object> subscription) {
        Object end = subscription.get("current_period_end");
        if (end == null || "TRIAL".equals(subscription.get("subscription_status"))) {
            return null;
        }
        Instant instant = ((Timestamp) end).toInstant();
        return instant.isAfter(Instant.now()) ? instant : null;
    }

    /**
     * Rejects (400) a new request while the teacher already has a pending plan or add-on payment. Locks the teacher's
     * profile row first (until commit) so two concurrent requests cannot both pass the count.
     */
    private void ensureNoPendingRequest(Long teacherId) {
        jdbc.sql("select user_id from identity.teacher_profiles where user_id = ? for update").param(teacherId)
                .query(Long.class).optional();
        boolean hasPending = jdbc.sql("""
                        select count(*) from subscription.subscription_payments p
                        join subscription.teacher_subscriptions s on s.id = p.subscription_id
                        where s.teacher_id = ? and p.payment_status = 'PENDING'
                        """).param(teacherId).query(Long.class).single() > 0;
        if (hasPending) {
            throw ApiException.badRequest("Bạn đang có một yêu cầu chờ xác nhận, hãy huỷ yêu cầu đó trước");
        }
    }

    /**
     * The teacher's add-ons to renew with a plan payment, with the catalog prices (id, addon_id, extra_bytes,
     * period_end, addon_name, monthly_price, yearly_price). Only add-ons ending before {@code newPeriodEnd} need
     * renewing, and none when the target plan has unlimited storage. {@code ids} null = every such add-on in force; a
     * given id that is not the teacher's add-on in force → 404, one that needs no renewal → 400.
     */
    private List<Map<String, Object>> addonsToRenewWithPlan(Long teacherId, Long planId, List<Long> ids, Instant newPeriodEnd) {
        boolean unlimitedStorage = jdbc.sql("""
                        select limit_value from subscription.subscription_plan_limits
                        where plan_id = ? and limit_code = 'MAX_STORAGE_BYTES' and limit_value is not null
                        """).param(planId).query(Long.class).optional().isEmpty();
        String select = """
                select t.id, t.addon_id, t.extra_bytes, t.period_end, a.addon_name, a.monthly_price, a.yearly_price
                from subscription.teacher_storage_addons t
                join subscription.storage_addons a on a.id = t.addon_id
                where t.teacher_id = ? and t.addon_status = 'ACTIVE' and t.period_end > now()
                """;
        if (ids == null) {
            if (unlimitedStorage) {
                return List.of();
            }
            return jdbc.sql(select + " and t.period_end < ? order by t.id").params(teacherId, Timestamp.from(newPeriodEnd))
                    .query().listOfRows();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Long id : ids.stream().filter(Objects::nonNull).distinct().toList()) {
            Map<String, Object> addon = jdbc.sql(select + " and t.id = ?").params(teacherId, id).query().listOfRows().stream()
                    .findFirst().orElseThrow(() -> ApiException.notFound("gói dung lượng"));
            if (unlimitedStorage) {
                throw ApiException.badRequest("Gói này không giới hạn dung lượng, không cần gia hạn dung lượng mua thêm");
            }
            Instant addonEnd = ((Timestamp) addon.get("period_end")).toInstant();
            if (!addonEnd.isBefore(newPeriodEnd)) {
                throw ApiException.badRequest("Dung lượng " + addon.get("addon_name") + " đã có hạn đến "
                        + DAY.format(addonEnd.atZone(properties.zoneId())) + ", không cần gia hạn kèm gói này");
            }
            result.add(addon);
        }
        return result;
    }

    /** Inserts a PENDING bank-transfer payment with a fresh transfer reference and returns its id. */
    private Long insertPayment(Object subscriptionId, long amount, Instant start, Instant end, Long planId, String cycle,
                               Object planPriceId, Long teacherId, String kind) {
        return jdbc.sql("""
                        insert into subscription.subscription_payments
                          (subscription_id, amount, covered_period_start, covered_period_end, payment_method,
                           transfer_reference, payment_status, requested_plan_id, billing_cycle, plan_price_id,
                           requested_by_user_id, payment_kind)
                        values (?, ?, ?, ?, 'BANK_TRANSFER', ?, 'PENDING', ?, ?, ?, ?, ?) returning id
                        """)
                .params(subscriptionId, amount, Timestamp.from(start), Timestamp.from(end), "ES" + SecureTokens.readableCode(6),
                        planId, cycle, planPriceId, teacherId, kind)
                .query(Long.class).single();
    }

    /** Inserts one storage add-on line of a payment (teacherAddonId null for a purchase until it is confirmed). */
    private void insertAddonLine(Long paymentId, Object addonId, Object teacherAddonId, String lineType, Object extraBytes,
                                 String cycle, long fullCyclePrice, long amount) {
        jdbc.sql("""
                        insert into subscription.subscription_payment_addons
                          (payment_id, addon_id, teacher_addon_id, line_type, extra_bytes, billing_cycle, full_cycle_price, amount)
                        values (?, ?, ?, ?, ?, ?, ?, ?)
                        """).params(paymentId, addonId, teacherAddonId, lineType, extraBytes, cycle, fullCyclePrice, amount)
                .update();
    }

    /** Storage add-on lines of a payment with the add-on name, in insertion order. */
    private List<Map<String, Object>> addonLines(Long paymentId) {
        return jdbc.sql("""
                        select pa.id, pa.addon_id, pa.teacher_addon_id, pa.line_type, pa.extra_bytes, pa.billing_cycle,
                               pa.full_cycle_price, pa.amount, a.addon_name
                        from subscription.subscription_payment_addons pa
                        join subscription.storage_addons a on a.id = pa.addon_id
                        where pa.payment_id = ? order by pa.id
                        """).param(paymentId).query().listOfRows();
    }

    /** Renewal of the same plan continues after the paid period; any other plan starts now. */
    private static Instant coveredStart(Map<String, Object> current, Long planId) {
        Instant now = Instant.now();
        if (planId.equals(((Number) current.get("plan_id")).longValue()) && current.get("current_period_end") != null) {
            Instant end = ((Timestamp) current.get("current_period_end")).toInstant();
            return end.isAfter(now) ? end : now;
        }
        return now;
    }

    /** Adds one billing cycle (month or year) in the app time zone. */
    private Instant plusCycle(Instant start, String cycle) {
        ZonedDateTime zoned = start.atZone(properties.zoneId());
        return ("YEARLY".equals(cycle) ? zoned.plusYears(1) : zoned.plusMonths(1)).toInstant();
    }

    /**
     * Price of the plan and cycle in effect at the given time; rejects plans without a positive price for that cycle.
     */
    private Map<String, Object> priceAt(Long planId, String cycle, Instant at) {
        return jdbc.sql("""
                        select id, price_amount from subscription.subscription_plan_prices
                        where plan_id = ? and billing_cycle = ? and cancelled_at is null and effective_from <= ?
                        order by effective_from desc limit 1
                        """).params(planId, cycle, Timestamp.from(at)).query().listOfRows().stream().findFirst()
                .filter(p -> ((Number) p.get("price_amount")).longValue() > 0)
                .orElseThrow(() -> ApiException.badRequest("Gói chưa có giá cho chu kỳ này, vui lòng chọn chu kỳ khác"));
    }

    /**
     * Loads a pending plan or storage add-on payment with its teacher and plan (if any), row-locked so an admin
     * confirm/reject and a PayOS confirmation cannot both close it; 404 when not pending.
     */
    private Map<String, Object> pendingPayment(Long paymentId) {
        return jdbc.sql("""
                        select p.id, p.amount, p.requested_plan_id, p.billing_cycle, p.plan_price_id, p.payment_kind,
                               p.covered_period_start, p.covered_period_end, s.teacher_id, pl.plan_name
                        from subscription.subscription_payments p
                        join subscription.teacher_subscriptions s on s.id = p.subscription_id
                        left join subscription.subscription_plans pl on pl.id = p.requested_plan_id
                        where p.id = ? and p.payment_status = 'PENDING'
                        for update of p
                        """).param(paymentId).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("yêu cầu thanh toán đang chờ"));
    }

    /**
     * Payment rows matching the WHERE clause (max 200, newest first) with their storage add-on lines (loaded in one
     * query for all rows) and description; pending rows include the VietQR image URL.
     */
    private List<PaymentRequestResponse> payments(String where, Object... params) {
        var spec = jdbc.sql("""
                select p.id, p.amount, p.billing_cycle, p.transfer_reference, p.payment_status, p.created_at, p.confirmed_at,
                       p.covered_period_start, p.covered_period_end, p.admin_note, p.transaction_reference, p.payment_method,
                       p.payment_kind, pl.plan_code, pl.plan_name, s.teacher_id, tp.full_name, u.email
                from subscription.subscription_payments p
                join subscription.teacher_subscriptions s on s.id = p.subscription_id
                left join subscription.subscription_plans pl on pl.id = p.requested_plan_id
                join identity.teacher_profiles tp on tp.user_id = s.teacher_id
                join identity.users u on u.id = s.teacher_id
                """ + where + " order by p.created_at desc limit 200");
        if (params != null && params.length > 0) {
            spec = spec.params(params);
        }
        Optional<BillingAccountService.ActiveBillingAccount> account = billingAccountService.active();
        List<Long> ids = new ArrayList<>();
        List<Function<Map<Long, List<PaymentAddonLineResponse>>, PaymentRequestResponse>> rows = spec
                .<Function<Map<Long, List<PaymentAddonLineResponse>>, PaymentRequestResponse>>query((rs, i) -> {
            long id = rs.getLong("id");
            ids.add(id);
            long amount = rs.getLong("amount");
            String status = rs.getString("payment_status");
            String reference = rs.getString("transfer_reference");
            String qr = account.isPresent() && "PENDING".equals(status) && reference != null
                    ? vietQr(account.get(), amount, reference) : null;
            long teacherId = rs.getLong("teacher_id");
            String teacherName = rs.getString("full_name");
            String email = rs.getString("email");
            String planCode = rs.getString("plan_code");
            String planName = rs.getString("plan_name");
            String cycle = rs.getString("billing_cycle");
            Instant createdAt = rs.getTimestamp("created_at").toInstant();
            Instant confirmedAt = rs.getTimestamp("confirmed_at") == null ? null : rs.getTimestamp("confirmed_at").toInstant();
            Instant coveredStart = rs.getTimestamp("covered_period_start").toInstant();
            Instant coveredEnd = rs.getTimestamp("covered_period_end").toInstant();
            String adminNote = rs.getString("admin_note");
            String transactionReference = rs.getString("transaction_reference");
            String method = rs.getString("payment_method");
            String kind = rs.getString("payment_kind");
            return lines -> {
                List<PaymentAddonLineResponse> own = lines.getOrDefault(id, List.of());
                return new PaymentRequestResponse(id, teacherId, teacherName, email, planCode, planName, cycle, amount,
                        reference, status, createdAt, confirmedAt, coveredStart, coveredEnd, adminNote, transactionReference,
                        qr, method, kind, describe(kind, planName, cycle, own, coveredEnd), own);
            };
        }).list();
        Map<Long, List<PaymentAddonLineResponse>> lines = paymentAddonLines(ids);
        return rows.stream().map(row -> row.apply(lines)).toList();
    }

    /** Add-on lines of the given payments grouped by payment id (one query; empty map for no ids). */
    private Map<Long, List<PaymentAddonLineResponse>> paymentAddonLines(List<Long> paymentIds) {
        if (paymentIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<PaymentAddonLineResponse>> result = new LinkedHashMap<>();
        jdbc.sql("""
                        select pa.payment_id, a.addon_name, pa.extra_bytes, pa.line_type, pa.amount
                        from subscription.subscription_payment_addons pa
                        join subscription.storage_addons a on a.id = pa.addon_id
                        where pa.payment_id in (:ids) order by pa.id
                        """).param("ids", paymentIds)
                .query(rs -> {
                    result.computeIfAbsent(rs.getLong("payment_id"), k -> new ArrayList<>())
                            .add(new PaymentAddonLineResponse(rs.getString("addon_name"), rs.getLong("extra_bytes"),
                                    rs.getString("line_type"), rs.getLong("amount")));
                });
        return result;
    }

    /**
     * Human description of a payment: "Gói Pro · theo tháng" (+ " + dung lượng Thêm 5 GB" for add-ons renewed with
     * it) or, for a STORAGE_ADDON payment, "Dung lượng Thêm 5 GB · đến dd/MM/yyyy" / "· theo tháng" / "· gia hạn theo năm".
     */
    private String describe(String kind, String planName, String cycle, List<PaymentAddonLineResponse> lines, Instant coveredEnd) {
        String cycleText = "YEARLY".equals(cycle) ? "theo năm" : "theo tháng";
        if (!STORAGE_ADDON.equals(kind)) {
            String addons = lines.isEmpty() ? ""
                    : " + dung lượng " + lines.stream().map(PaymentAddonLineResponse::addonName).collect(Collectors.joining(", "));
            return "Gói " + Objects.toString(planName, "") + " · " + cycleText + addons;
        }
        if (lines.isEmpty()) {
            return "Dung lượng mua thêm";
        }
        PaymentAddonLineResponse line = lines.getFirst();
        String suffix = switch (line.lineType()) {
            case "PURCHASE_UNTIL_PLAN_END" -> " · đến " + DAY.format(coveredEnd.atZone(properties.zoneId()));
            case "RENEW_OWN_CYCLE" -> " · gia hạn " + cycleText;
            default -> " · " + cycleText;
        };
        return "Dung lượng " + line.addonName() + suffix;
    }

    /** EduScrib's receiving bank account in effect (admin's, else environment), or null when not configured. */
    private BillingAccountResponse billingAccount() {
        return billingAccountService.active()
                .map(a -> new BillingAccountResponse(a.bankShortName(), a.accountNumber(), a.accountHolderName()))
                .orElse(null);
    }

    /** VietQR image URL to the given receiving account with amount, transfer reference and account name. */
    private static String vietQr(BillingAccountService.ActiveBillingAccount billing, long amount, String reference) {
        return UriComponentsBuilder.fromUriString("https://img.vietqr.io/image/{bin}-{account}-compact2.png")
                .queryParam("amount", amount)
                .queryParam("addInfo", reference)
                .queryParam("accountName", billing.accountHolderName())
                .buildAndExpand(billing.bankBin(), billing.accountNumber())
                .encode().toUriString();
    }

    /** Email of a user, or null. */
    private String emailOf(Long userId) {
        return jdbc.sql("select email from identity.users where id = ?").param(userId).query(String.class).optional().orElse(null);
    }

    /** Trimmed value, or null when blank. */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
