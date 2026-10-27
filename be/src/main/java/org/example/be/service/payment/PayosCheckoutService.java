package org.example.be.service.payment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.config.EduscribProperties;
import org.example.be.dto.finance.FinanceDtos.GatewayPaymentResult;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.dto.payment.PayosDtos.CheckoutResponse;
import org.example.be.dto.payment.PayosDtos.CheckoutStatusResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PendingPlanPayment;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.entity.payment.PayosCheckout;
import org.example.be.entity.payment.PayosTransaction;
import org.example.be.exception.ApiException;
import org.example.be.repository.finance.TuitionInvoiceRepository;
import org.example.be.repository.payment.PayosCheckoutRepository;
import org.example.be.repository.payment.PayosTransactionRepository;
import org.example.be.service.audit.AuditLogService;
import org.example.be.service.finance.InvoiceService;
import org.example.be.service.notification.NotificationService;
import org.example.be.service.portal.StudentPortalService;
import org.example.be.service.subscription.SubscriptionBillingService;
import org.example.be.service.subscription.SubscriptionPaymentClosedEvent;
import org.example.be.util.SecureTokens;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongFunction;

/**
 * PayOS payment links and the recording of money PayOS reports. Tuition links use the teacher's own PayOS account
 * (money goes straight to the teacher), plan links use EduScrib's system account. Money comes from the webhook (one
 * transfer) or from reconciliation (paid total, GET payment link when the payer returns) and is counted once per
 * checkout by amount, with the checkout row locked so both paths can run concurrently.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayosCheckoutService {

    /** Reference prefix of reconciliation rows ("SYNC:<amountPaid>"). */
    static final String SYNC_PREFIX = "SYNC:";

    private static final Duration SYNC_INTERVAL = Duration.ofSeconds(10);
    /** How long after expiry a locally closed, unpaid link is still reconciled (the PayOS cancel may have failed). */
    private static final Duration CLOSED_SYNC_GRACE = Duration.ofHours(6);
    private static final Set<String> CLOSED_REMOTE_STATUSES = Set.of("CANCELLED", "EXPIRED", "FAILED");

    private final PayosCheckoutRepository checkoutRepository;
    private final PayosTransactionRepository transactionRepository;
    private final TeacherPayosAccountService accountService;
    private final SystemPayosAccountService systemPayos;
    private final InvoiceService invoiceService;
    private final TuitionInvoiceRepository invoiceRepository;
    private final StudentPortalService portalService;
    private final SubscriptionBillingService billingService;
    private final PayosGateway gateway;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final JdbcClient jdbc;
    private final EduscribProperties properties;

    // ----- creating links -----

    /**
     * PayOS link for one of the student's own invoices (404 for other students' invoices and drafts/void ones; 400 when
     * nothing is left to pay or the teacher has not activated PayOS).
     */
    @Transactional
    public CheckoutResponse studentInvoiceCheckout(Long userId, Long invoiceId) {
        Long studentId = portalService.requireStudent(userId).getId();
        invoiceService.forStudent(studentId, invoiceId); // 404 unless it is the student's own issued invoice
        Long teacherId = invoiceRepository.findById(invoiceId).map(TuitionInvoice::getTeacherId)
                .orElseThrow(() -> ApiException.notFound("phiếu học phí"));
        return invoiceCheckout(invoiceId, teacherId, userId);
    }

    /** PayOS link from the public payment page /pay/{token}; 404 for an unknown token or a draft/void invoice. */
    @Transactional
    public CheckoutResponse publicInvoiceCheckout(String token) {
        TuitionInvoice entity = invoiceService.invoiceForPaymentToken(token);
        return invoiceCheckout(entity.getId(), entity.getTeacherId(), null);
    }

    /**
     * PayOS link (EduScrib's account) for the teacher's own pending plan payment; 404 when not theirs or not pending,
     * 400 when no system PayOS configuration is in effect. The new link remembers the system account it was created
     * with (null = environment keys), so its webhook and reconciliation keep using those keys. Only a link of the
     * account in effect is reused: open links of another account (keys changed, or a stored row became unreadable) are
     * closed and cancelled at PayOS with their own keys (best-effort) before a new link is created.
     */
    @Transactional
    public CheckoutResponse subscriptionCheckout(Long teacherId, Long paymentId) {
        SystemPayosAccountService.ActiveConfig config = systemPayos.active()
                .orElseThrow(() -> ApiException.badRequest("Chưa bật thanh toán PayOS"));
        PendingPlanPayment payment = billingService.pendingPaymentForTeacher(teacherId, paymentId)
                .orElseThrow(() -> ApiException.notFound("yêu cầu thanh toán"));
        String reference = payment.transferReference();
        LongFunction<String> description = orderCode -> reference != null && reference.matches("[A-Za-z0-9]{1,9}")
                ? reference : PayosSignature.fallbackDescription(orderCode);
        List<PayosCheckout> open = closeLinksOfOtherAccounts(
                checkoutRepository.findBySubscriptionPaymentIdAndCheckoutStatusOrderByCreatedAtDesc(paymentId,
                        PayosCheckout.Status.PENDING), config.accountId());
        PayosCheckout checkout = reuseOrCreate(open, config.credentials(), payment.amount(), description, created -> {
            created.setPurpose(PayosCheckout.Purpose.SUBSCRIPTION);
            created.setSystemAccountId(config.accountId());
            created.setTeacherId(teacherId);
            created.setSubscriptionPaymentId(paymentId);
            created.setCreatedByUserId(teacherId);
        });
        return toCheckoutResponse(checkout);
    }

    /**
     * Closes the open plan links that were not created with the system account in effect (CANCELLED while unexpired,
     * else EXPIRED) and cancels them at PayOS with their own account's keys when still readable (best-effort); returns
     * the links of the account in effect, which may be reused.
     */
    private List<PayosCheckout> closeLinksOfOtherAccounts(List<PayosCheckout> openLinks, Long activeAccountId) {
        Instant now = Instant.now();
        List<PayosCheckout> current = new ArrayList<>();
        for (PayosCheckout existing : openLinks) {
            if (Objects.equals(existing.getSystemAccountId(), activeAccountId)) {
                current.add(existing);
            } else if (existing.getExpiresAt().isAfter(now)) {
                existing.setCheckoutStatus(PayosCheckout.Status.CANCELLED);
                systemPayos.credentialsForCheckout(existing.getSystemAccountId())
                        .ifPresent(c -> cancelQuietly(c, existing.getOrderCode(), "Đã tạo link mới"));
            } else {
                existing.setCheckoutStatus(PayosCheckout.Status.EXPIRED);
            }
        }
        return current;
    }

    /**
     * Shared tuition flow (caller already checked access): locks the invoice row so concurrent requests cannot create
     * two links, checks it can be paid online, then reuses or creates the link.
     */
    private CheckoutResponse invoiceCheckout(Long invoiceId, Long teacherId, Long createdBy) {
        TuitionInvoice entity = invoiceRepository.findWithLockByIdAndTeacherId(invoiceId, teacherId)
                .orElseThrow(() -> ApiException.notFound("phiếu học phí"));
        InvoiceResponse invoice = invoiceService.get(teacherId, invoiceId);
        boolean open = invoice.status() == TuitionInvoice.Status.ISSUED || invoice.status() == TuitionInvoice.Status.PARTIALLY_PAID;
        if (!open || invoice.remainingAmount() <= 0) {
            throw ApiException.badRequest("Phiếu không còn khoản cần thanh toán");
        }
        if (!invoice.payosEnabled()) {
            throw ApiException.badRequest("Giáo viên chưa bật thanh toán PayOS");
        }
        PayosGateway.Credentials credentials = accountService.credentials(entity.getTeacherId())
                .orElseThrow(() -> ApiException.badRequest("Giáo viên chưa bật thanh toán PayOS"));
        long amount = InvoiceService.checkoutAmount(invoice);
        List<PayosCheckout> openLinks = checkoutRepository.findByInvoiceIdAndCheckoutStatusOrderByCreatedAtDesc(
                entity.getId(), PayosCheckout.Status.PENDING);
        PayosCheckout checkout = reuseOrCreate(openLinks, credentials, amount,
                orderCode -> PayosSignature.tuitionDescription(entity.getInvoiceNumber(), orderCode), created -> {
                    created.setPurpose(PayosCheckout.Purpose.TUITION_INVOICE);
                    created.setTeacherId(entity.getTeacherId());
                    created.setInvoiceId(entity.getId());
                    created.setCreatedByUserId(createdBy);
                });
        return toCheckoutResponse(checkout);
    }

    /**
     * Returns an open, unexpired link for the same amount (protects the public endpoint from creating links in a
     * loop); otherwise expires/cancels the old ones (PayOS cancel best-effort) and creates a new link. The PayOS call
     * runs inside the transaction; the order code comes from a global sequence, so any PayOS error (any code other than
     * "00") is reported as a 400 without retrying.
     */
    private PayosCheckout reuseOrCreate(List<PayosCheckout> openLinks, PayosGateway.Credentials credentials, long amount,
                                        LongFunction<String> description, java.util.function.Consumer<PayosCheckout> target) {
        Instant now = Instant.now();
        for (PayosCheckout existing : openLinks) {
            if (existing.getAmount() == amount && existing.getCheckoutUrl() != null
                    && existing.getExpiresAt().isAfter(now.plusSeconds(60))) {
                return existing;
            }
        }
        for (PayosCheckout existing : openLinks) {
            if (existing.getExpiresAt().isAfter(now)) {
                existing.setCheckoutStatus(PayosCheckout.Status.CANCELLED);
                cancelQuietly(credentials, existing.getOrderCode(), "Đã tạo link mới");
            } else {
                existing.setCheckoutStatus(PayosCheckout.Status.EXPIRED);
            }
        }
        String publicToken = SecureTokens.randomUrlToken();
        String resultUrl = appUrl() + "/payment/result?ref=" + publicToken;
        Instant expiresAt = now.plus(properties.payosLinkTtl());
        long orderCode = checkoutRepository.nextOrderCode();
        PayosGateway.CreatedLink link;
        try {
            link = gateway.createPaymentLink(credentials, new PayosGateway.CreateLinkCommand(orderCode, amount,
                    description.apply(orderCode), resultUrl, resultUrl, expiresAt));
        } catch (PayosException e) {
            throw linkError(e);
        }
        PayosCheckout checkout = new PayosCheckout();
        target.accept(checkout);
        checkout.setOrderCode(orderCode);
        checkout.setPublicToken(publicToken);
        checkout.setAmount(amount);
        checkout.setDescription(description.apply(orderCode));
        checkout.setPaymentLinkId(blankToNull(link.paymentLinkId()));
        checkout.setCheckoutUrl(link.checkoutUrl());
        checkout.setExpiresAt(expiresAt);
        return checkoutRepository.save(checkout);
    }

    // ----- result page / reconciliation -----

    /**
     * State of a checkout for the result page. While it is PENDING or NEEDS_REVIEW — or CANCELLED/EXPIRED locally
     * without money and at most a few hours past its expiry (the PayOS cancel may have failed, so it could still have
     * been paid) — PayOS is asked for the real state (at most every 10 s per checkout) and any money not yet recorded
     * is applied. PAID links are not reconciled again. Query parameters PayOS appends to the return URL are never
     * trusted. 404 for an unknown ref.
     */
    @Transactional
    public CheckoutStatusResponse status(String ref) {
        PayosCheckout checkout = (ref == null || ref.isBlank() ? Optional.<PayosCheckout>empty()
                : checkoutRepository.findWithLockByPublicToken(ref))
                .orElseThrow(() -> ApiException.notFound("giao dịch thanh toán"));
        Instant now = Instant.now();
        PayosCheckout.Status current = checkout.getCheckoutStatus();
        boolean closedUnpaid = (current == PayosCheckout.Status.CANCELLED || current == PayosCheckout.Status.EXPIRED)
                && checkout.getAmountReceived() == 0 && now.isBefore(checkout.getExpiresAt().plus(CLOSED_SYNC_GRACE));
        boolean open = current == PayosCheckout.Status.PENDING || current == PayosCheckout.Status.NEEDS_REVIEW || closedUnpaid;
        if (open && (checkout.getLastSyncedAt() == null || checkout.getLastSyncedAt().plus(SYNC_INTERVAL).isBefore(now))) {
            checkout.setLastSyncedAt(now);
            credentialsFor(checkout).ifPresent(credentials -> reconcile(checkout, credentials));
        }
        return toStatusResponse(checkout);
    }

    /**
     * Applies what PayOS reports for the link. GET payment-request gives only the paid total (transaction details are
     * not documented), so a higher amountPaid is recorded as one "SYNC:<amountPaid>" notification; the amount-based
     * counting in {@link #count} makes a later webhook for the same money a no-op. A link PayOS reports as
     * cancelled/expired/failed without money is closed locally.
     */
    private void reconcile(PayosCheckout checkout, PayosGateway.Credentials credentials) {
        PayosGateway.LinkInfo info;
        try {
            info = gateway.getPaymentLink(credentials, checkout.getOrderCode());
        } catch (PayosException e) {
            log.info("PayOS reconciliation of order {} failed: {}", checkout.getOrderCode(), e.getCode());
            return;
        }
        if (info.amountPaid() > checkout.getReconciledAmountPaid()) {
            String reference = SYNC_PREFIX + info.amountPaid();
            if (!transactionRepository.existsByCheckoutIdAndReference(checkout.getId(), reference)) {
                checkout.setReconciledAmountPaid(info.amountPaid());
                count(checkout, reference, info.amountPaid(), Instant.now(), PayosTransaction.Source.SYNC);
            }
        }
        if (checkout.getAmountReceived() == 0 && checkout.getCheckoutStatus() == PayosCheckout.Status.PENDING
                && CLOSED_REMOTE_STATUSES.contains(info.status())) {
            checkout.setCheckoutStatus("EXPIRED".equals(info.status()) ? PayosCheckout.Status.EXPIRED : PayosCheckout.Status.CANCELLED);
        }
    }

    // ----- recording money -----

    /**
     * Records one bank transfer reported by a (signature-checked) webhook on a row-locked checkout. The same webhook
     * sent again (same reference) is ignored; a transfer already covered by an earlier reconciliation counts 0 (see
     * {@link #count}). Money is processed even when the local checkout was already cancelled or expired.
     *
     * @param reference   bank reference; blank → paymentLinkId:transactionDateTime:amount (stable across retries)
     * @param rawDateTime transactionDateTime exactly as PayOS sent it ("yyyy-MM-dd HH:mm:ss", Vietnam time)
     */
    @Transactional
    public void applyWebhookTransfer(PayosCheckout checkout, String reference, long amount, String rawDateTime) {
        if (amount <= 0) {
            return;
        }
        String ref = reference == null || reference.isBlank()
                ? Optional.ofNullable(checkout.getPaymentLinkId()).orElse(String.valueOf(checkout.getOrderCode()))
                        + ":" + Objects.toString(rawDateTime, "") + ":" + amount
                : reference.trim();
        ref = ref.length() > 100 ? ref.substring(0, 100) : ref;
        if (transactionRepository.existsByCheckoutIdAndReference(checkout.getId(), ref)) {
            return;
        }
        checkout.setWebhookAmountTotal(checkout.getWebhookAmountTotal() + amount);
        count(checkout, ref, amount, PayosGateway.parseTransactionTime(rawDateTime), PayosTransaction.Source.WEBHOOK);
    }

    /**
     * Counts money once per checkout. Webhooks (one transfer each) and reconciliation (paid total only) may describe
     * the same money, so they are never added together: counted = max(sum of distinct webhook transfers, highest
     * reconciled amountPaid), and only {@code counted - amountReceived} is applied (0 → ALREADY_COUNTED). Tuition: the
     * invoice gets a PAYOS payment + receipt, or the money is flagged NEEDS_REVIEW when the invoice is no longer open
     * or the amount is above what is left. Plan: the request is confirmed once the counted total reaches its amount.
     */
    private void count(PayosCheckout checkout, String reference, long reportedAmount, Instant at,
                       PayosTransaction.Source source) {
        long counted = Math.max(checkout.getWebhookAmountTotal(), checkout.getReconciledAmountPaid());
        long delta = counted - checkout.getAmountReceived();
        PayosTransaction transaction = new PayosTransaction();
        transaction.setCheckoutId(checkout.getId());
        transaction.setReference(reference);
        transaction.setAmount(reportedAmount);
        transaction.setAppliedAmount(Math.max(delta, 0));
        transaction.setTransactionAt(at != null ? at : Instant.now());
        transaction.setSource(source);
        if (delta <= 0) {
            transaction.setOutcome(PayosTransaction.Outcome.ALREADY_COUNTED);
        } else {
            checkout.setAmountReceived(counted);
            if (checkout.getPurpose() == PayosCheckout.Purpose.TUITION_INVOICE) {
                applyTuition(checkout, transaction);
            } else {
                applySubscription(checkout, transaction);
            }
        }
        transactionRepository.save(transaction);
        transactionRepository.flush();
    }

    /** Tuition money (the row's applied amount): records a PAYOS payment on the invoice, or flags it for review. */
    private void applyTuition(PayosCheckout checkout, PayosTransaction transaction) {
        GatewayPaymentResult result = invoiceService.recordGatewayPayment(checkout.getTeacherId(), checkout.getInvoiceId(),
                transaction.getAppliedAmount(), transaction.getTransactionAt(), transaction.getReference(),
                "Tự động ghi nhận qua PayOS (mã đơn " + checkout.getOrderCode() + ")");
        if (result.recorded()) {
            transaction.setOutcome(PayosTransaction.Outcome.APPLIED);
            transaction.setTuitionPaymentId(result.paymentId());
            if (checkout.getAmountReceived() >= checkout.getAmount()) {
                checkout.setCheckoutStatus(PayosCheckout.Status.PAID);
                checkout.setPaidAt(transaction.getTransactionAt());
            }
            return;
        }
        String invoiceNumber = invoiceRepository.findById(checkout.getInvoiceId()).map(TuitionInvoice::getInvoiceNumber).orElse("");
        flagForReview(checkout, transaction, result.rejectReason());
        notificationService.notify(checkout.getTeacherId(), "PAYOS_PAYMENT_REVIEW",
                "Thanh toán PayOS cần kiểm tra",
                "Nhận " + money(transaction.getAppliedAmount()) + " qua PayOS cho phiếu " + invoiceNumber + " nhưng "
                        + result.rejectReason() + " — kiểm tra và ghi nhận tay/hoàn tiền", "/app/tuition");
        auditReview(checkout, transaction, result.rejectReason());
    }

    /**
     * Plan money: once the counted total reaches the requested amount the plan is activated by PayOS. Too little money
     * or a request that is no longer pending is flagged for the admin.
     */
    private void applySubscription(PayosCheckout checkout, PayosTransaction transaction) {
        checkoutRepository.flush();
        Long paymentId = checkout.getSubscriptionPaymentId();
        if (checkout.getAmountReceived() < checkout.getAmount()) {
            String note = "PayOS: đã nhận " + money(checkout.getAmountReceived()) + "/" + money(checkout.getAmount());
            flagForReview(checkout, transaction, "Chưa đủ số tiền");
            billingService.noteGatewayIssue(paymentId, note);
            auditReview(checkout, transaction, note);
            return;
        }
        if (billingService.confirmByGateway(paymentId, transaction.getReference(), checkout.getAmountReceived())) {
            transaction.setOutcome(PayosTransaction.Outcome.APPLIED);
            checkout.setCheckoutStatus(PayosCheckout.Status.PAID);
            checkout.setPaidAt(transaction.getTransactionAt());
            checkout.setReviewNote(null);
            return;
        }
        String reason = "yêu cầu thanh toán gói không còn chờ xác nhận";
        flagForReview(checkout, transaction, reason);
        billingService.noteGatewayIssue(paymentId, "PayOS: nhận " + money(transaction.getAppliedAmount()) + " sau khi " + reason);
        notifyAdmins("Thanh toán gói qua PayOS cần kiểm tra",
                "Nhận " + money(transaction.getAppliedAmount()) + " qua PayOS (mã đơn " + checkout.getOrderCode() + ") nhưng "
                        + reason + " — kiểm tra và hoàn tiền nếu cần");
        auditReview(checkout, transaction, reason);
    }

    /** Marks the transaction and its checkout NEEDS_REVIEW with the reason. */
    private static void flagForReview(PayosCheckout checkout, PayosTransaction transaction, String reason) {
        transaction.setOutcome(PayosTransaction.Outcome.NEEDS_REVIEW);
        transaction.setOutcomeNote(truncate(reason));
        checkout.setCheckoutStatus(PayosCheckout.Status.NEEDS_REVIEW);
        checkout.setReviewNote(truncate(reason));
    }

    /** Audit row (system actor) for money that could not be applied automatically. */
    private void auditReview(PayosCheckout checkout, PayosTransaction transaction, String reason) {
        auditLogService.record(null, checkout.getTeacherId(), "PAYOS_PAYMENT_NEEDS_REVIEW", "payos_checkouts", checkout.getId(),
                null, Map.of("orderCode", checkout.getOrderCode(), "amount", transaction.getAppliedAmount(),
                        "reference", transaction.getReference(), "reason", reason));
    }

    /** In-app notification to the (single) admin account. */
    private void notifyAdmins(String title, String body) {
        for (Long adminId : jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).list()) {
            notificationService.notify(adminId, "PAYOS_PAYMENT_REVIEW", title, body, "/admin/payments");
        }
    }

    // ----- closing links -----

    /**
     * A plan payment was closed by hand (teacher cancelled, admin confirmed or rejected): open PayOS links of it are
     * cancelled locally and at PayOS (best-effort; failures never break the closing action). Runs synchronously in
     * the closing transaction.
     */
    @EventListener
    public void onSubscriptionPaymentClosed(SubscriptionPaymentClosedEvent event) {
        List<PayosCheckout> open = checkoutRepository.findBySubscriptionPaymentIdAndCheckoutStatusOrderByCreatedAtDesc(
                event.paymentId(), PayosCheckout.Status.PENDING);
        for (PayosCheckout checkout : open) {
            checkout.setCheckoutStatus(PayosCheckout.Status.CANCELLED);
            checkoutRepository.save(checkout);
            systemPayos.credentialsForCheckout(checkout.getSystemAccountId())
                    .ifPresent(c -> cancelQuietly(c, checkout.getOrderCode(), "Yêu cầu thanh toán đã đóng"));
        }
    }

    // ----- helpers -----

    /**
     * Keys of the PayOS account a checkout was created with (plan: the system account stored on the link, null =
     * environment keys; tuition: the teacher's account); empty when no longer available.
     */
    private Optional<PayosGateway.Credentials> credentialsFor(PayosCheckout checkout) {
        if (checkout.getPurpose() == PayosCheckout.Purpose.SUBSCRIPTION) {
            return systemPayos.credentialsForCheckout(checkout.getSystemAccountId());
        }
        return accountService.credentials(checkout.getTeacherId());
    }

    /** Best-effort PayOS cancel; failures are only logged. */
    private void cancelQuietly(PayosGateway.Credentials credentials, long orderCode, String reason) {
        try {
            gateway.cancelPaymentLink(credentials, orderCode, reason);
        } catch (RuntimeException e) {
            log.info("PayOS cancel of order {} failed: {}", orderCode, e.getMessage());
        }
    }

    /** 400 with PayOS's reason when a link cannot be created. */
    private static ApiException linkError(PayosException e) {
        return ApiException.badRequest("Không tạo được link PayOS: " + e.getDesc());
    }

    /** Response pointing the payer to PayOS's checkout page. */
    private static CheckoutResponse toCheckoutResponse(PayosCheckout checkout) {
        return new CheckoutResponse(checkout.getCheckoutUrl(), checkout.getAmount(), checkout.getExpiresAt(),
                checkout.getPublicToken());
    }

    /** Result page data: an unpaid PENDING link past its expiry shows as EXPIRED; no internal ids. */
    private CheckoutStatusResponse toStatusResponse(PayosCheckout checkout) {
        PayosCheckout.Status status = checkout.getCheckoutStatus();
        if (status == PayosCheckout.Status.PENDING && checkout.getAmountReceived() == 0
                && checkout.getExpiresAt().isBefore(Instant.now())) {
            status = PayosCheckout.Status.EXPIRED;
        }
        String title;
        String returnPath;
        if (checkout.getPurpose() == PayosCheckout.Purpose.SUBSCRIPTION) {
            title = billingService.paymentTitle(checkout.getSubscriptionPaymentId()).orElse("Gói EduScrib");
            returnPath = "/app/billing";
        } else {
            TuitionInvoice invoice = invoiceRepository.findById(checkout.getInvoiceId()).orElse(null);
            title = "Học phí · phiếu " + (invoice != null ? invoice.getInvoiceNumber() : "");
            returnPath = checkout.getCreatedByUserId() != null || invoice == null || invoice.getPublicPaymentToken() == null
                    ? "/learn/tuition" : "/pay/" + invoice.getPublicPaymentToken();
        }
        return new CheckoutStatusResponse(checkout.getPublicToken(), checkout.getPurpose().name(), status.name(),
                checkout.getAmount(), checkout.getAmountReceived(), title, returnPath, checkout.getPaidAt());
    }

    /** App base URL without trailing slash. */
    private String appUrl() {
        String url = properties.appUrl();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    /** Trimmed value, or null when blank. */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** Limits a note to the 500-character columns. */
    private static String truncate(String value) {
        return value == null || value.length() <= 500 ? value : value.substring(0, 500);
    }

    /** Formats VND as "1.800.000 đ". */
    private static String money(long amount) {
        return NumberFormat.getInstance(Locale.forLanguageTag("vi-VN")).format(amount) + " đ";
    }
}
