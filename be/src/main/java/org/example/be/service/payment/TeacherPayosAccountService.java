package org.example.be.service.payment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.auth.security.SecretCipher;
import org.example.be.config.EduscribProperties;
import org.example.be.dto.payment.PayosDtos.PayosAccountResponse;
import org.example.be.dto.payment.PayosDtos.PayosConnectRequest;
import org.example.be.dto.payment.PayosDtos.PayosIssueResponse;
import org.example.be.entity.payment.PayosCheckout;
import org.example.be.entity.payment.TeacherPayosAccount;
import org.example.be.exception.ApiException;
import org.example.be.repository.payment.PayosCheckoutRepository;
import org.example.be.repository.payment.TeacherPayosAccountRepository;
import org.example.be.service.audit.AuditLogService;
import org.example.be.util.SecureTokens;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A teacher's own PayOS account for tuition: keys encrypted at rest (AES-GCM via {@link SecretCipher}), a private
 * webhook URL per teacher, and PayOS's confirm-webhook check. PayOS is offered on the teacher's invoices only once the
 * webhook is confirmed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TeacherPayosAccountService {

    static final String KEYS_UNREADABLE = "Cần nhập lại khoá PayOS";

    private final TeacherPayosAccountRepository accountRepository;
    private final PayosCheckoutRepository checkoutRepository;
    private final SecretCipher cipher;
    private final PayosGateway gateway;
    private final TransactionTemplate transactions;
    private final JdbcClient jdbc;
    private final AuditLogService auditLogService;
    private final EduscribProperties properties;

    /** Connection state of the teacher's PayOS account (never the full keys) with recent payments needing review. */
    @Transactional(readOnly = true)
    public PayosAccountResponse status(Long teacherId) {
        return accountRepository.findByTeacherId(teacherId).map(this::toResponse)
                .orElseGet(() -> new PayosAccountResponse(false, false, null, null, null, null, null, null, null, List.of()));
    }

    /**
     * Saves (or replaces) the teacher's PayOS keys, then asks PayOS to confirm the teacher's webhook URL. Not one
     * transaction on purpose: the keys are committed first because PayOS calls the webhook back during the
     * confirmation and the webhook must find the account; the result is stored in a second transaction. The keys stay
     * saved when the confirmation fails (lastError tells why, "Xác minh lại" retries). Switching to another PayOS
     * channel (different client id) cancels the open tuition links of the old one (PayOS cancel best-effort, old keys).
     */
    public PayosAccountResponse connect(Long teacherId, PayosConnectRequest request) {
        String clientId = request.clientId().trim();
        String apiKey = request.apiKey().trim();
        String checksumKey = request.checksumKey().trim();
        List<Long> orphanedOrders = new ArrayList<>();
        AtomicReference<PayosGateway.Credentials> oldCredentials = new AtomicReference<>();
        String token = transactions.execute(tx -> {
            TeacherPayosAccount account = accountRepository.findByTeacherId(teacherId).orElseGet(() -> {
                TeacherPayosAccount created = new TeacherPayosAccount();
                created.setTeacherId(teacherId);
                created.setWebhookToken(SecureTokens.randomUrlToken());
                return created;
            });
            if (account.getId() != null) {
                // Another PayOS channel: open links of the old one could never be reconciled with the new keys
                Optional<PayosGateway.Credentials> previous = decrypt(account);
                if (previous.isEmpty() || !previous.get().clientId().equals(clientId)) {
                    previous.ifPresent(oldCredentials::set);
                    for (PayosCheckout checkout : checkoutRepository.findByTeacherIdAndPurposeAndCheckoutStatus(teacherId,
                            PayosCheckout.Purpose.TUITION_INVOICE, PayosCheckout.Status.PENDING)) {
                        checkout.setCheckoutStatus(PayosCheckout.Status.CANCELLED);
                        orphanedOrders.add(checkout.getOrderCode());
                    }
                }
            }
            account.setClientIdEncrypted(cipher.encrypt(clientId));
            account.setApiKeyEncrypted(cipher.encrypt(apiKey));
            account.setChecksumKeyEncrypted(cipher.encrypt(checksumKey));
            account.setClientIdLast4(last4(clientId));
            account.setApiKeyLast4(last4(apiKey));
            account.setChecksumKeyLast4(last4(checksumKey));
            account.setWebhookConfirmedAt(null);
            account.setLastError(null);
            accountRepository.save(account);
            auditLogService.record(teacherId, teacherId, "PAYOS_CONNECTED", "teacher_payos_accounts", account.getId(),
                    null, Map.of("clientIdLast4", account.getClientIdLast4()));
            return account.getWebhookToken();
        });
        if (oldCredentials.get() != null) {
            orphanedOrders.forEach(orderCode -> cancelQuietly(oldCredentials.get(), orderCode, "Giáo viên đổi tài khoản PayOS"));
        }
        confirmWebhook(teacherId, new PayosGateway.Credentials(clientId, apiKey, checksumKey), token);
        return transactions.execute(tx -> status(teacherId));
    }

    /** Retries PayOS's webhook confirmation with the saved keys; 404 when PayOS is not connected. */
    public PayosAccountResponse verify(Long teacherId) {
        TeacherPayosAccount account = accountRepository.findByTeacherId(teacherId)
                .orElseThrow(() -> ApiException.notFound("kết nối PayOS"));
        Optional<PayosGateway.Credentials> credentials = decrypt(account);
        if (credentials.isEmpty()) {
            saveConfirmation(teacherId, null, KEYS_UNREADABLE);
        } else {
            confirmWebhook(teacherId, credentials.get(), account.getWebhookToken());
        }
        return transactions.execute(tx -> status(teacherId));
    }

    /**
     * Disconnects PayOS: open tuition links of the teacher are cancelled (PayOS cancel is best-effort) and the keys
     * deleted; webhooks to the old URL then answer 404. 404 when not connected.
     */
    @Transactional
    public void disconnect(Long teacherId) {
        TeacherPayosAccount account = accountRepository.findByTeacherId(teacherId)
                .orElseThrow(() -> ApiException.notFound("kết nối PayOS"));
        Optional<PayosGateway.Credentials> credentials = decrypt(account);
        for (PayosCheckout checkout : checkoutRepository.findByTeacherIdAndPurposeAndCheckoutStatus(teacherId,
                PayosCheckout.Purpose.TUITION_INVOICE, PayosCheckout.Status.PENDING)) {
            checkout.setCheckoutStatus(PayosCheckout.Status.CANCELLED);
            credentials.ifPresent(c -> cancelQuietly(c, checkout.getOrderCode(), "Giáo viên ngắt kết nối PayOS"));
        }
        auditLogService.record(teacherId, teacherId, "PAYOS_DISCONNECTED", "teacher_payos_accounts", account.getId(),
                Map.of("clientIdLast4", account.getClientIdLast4()), null);
        accountRepository.delete(account);
    }

    /** Decrypted keys of the teacher's account; empty when not connected or the keys cannot be decrypted. */
    @Transactional(readOnly = true)
    public Optional<PayosGateway.Credentials> credentials(Long teacherId) {
        return accountRepository.findByTeacherId(teacherId).flatMap(this::decrypt);
    }

    /** Account owning a webhook URL token. */
    @Transactional(readOnly = true)
    public Optional<TeacherPayosAccount> findByWebhookToken(String token) {
        return token == null || token.isBlank() ? Optional.empty() : accountRepository.findByWebhookToken(token);
    }

    /** Public webhook URL of a teacher token: {webhook-base-url}/api/v1/public/payos/webhooks/teachers/{token}. */
    public String webhookUrl(String token) {
        return properties.payosWebhookBaseUrl() + "/api/v1/public/payos/webhooks/teachers/" + token;
    }

    /** Calls PayOS confirm-webhook (outside any transaction) and stores the outcome. */
    private void confirmWebhook(Long teacherId, PayosGateway.Credentials credentials, String token) {
        try {
            gateway.confirmWebhook(credentials, webhookUrl(token));
            saveConfirmation(teacherId, Instant.now(), null);
        } catch (PayosException e) {
            log.info("PayOS webhook confirmation failed for teacher {}: {}", teacherId, e.getCode());
            saveConfirmation(teacherId, null, "Không xác minh được webhook với PayOS: " + e.getDesc());
        }
    }

    /** Stores the confirmation time (null = not confirmed) and the last error in its own transaction. */
    private void saveConfirmation(Long teacherId, Instant confirmedAt, String error) {
        transactions.executeWithoutResult(tx -> accountRepository.findByTeacherId(teacherId).ifPresent(account -> {
            account.setWebhookConfirmedAt(confirmedAt);
            account.setLastError(error == null ? null : error.length() > 500 ? error.substring(0, 500) : error);
        }));
    }

    /** Decrypts the keys; empty when they cannot be read (e.g. the server secret changed). */
    private Optional<PayosGateway.Credentials> decrypt(TeacherPayosAccount account) {
        try {
            return Optional.of(new PayosGateway.Credentials(cipher.decrypt(account.getClientIdEncrypted()),
                    cipher.decrypt(account.getApiKeyEncrypted()), cipher.decrypt(account.getChecksumKeyEncrypted())));
        } catch (RuntimeException e) {
            log.warn("PayOS keys of teacher {} cannot be decrypted", account.getTeacherId());
            return Optional.empty();
        }
    }

    /** Best-effort PayOS cancel; failures are only logged. */
    private void cancelQuietly(PayosGateway.Credentials credentials, long orderCode, String reason) {
        try {
            gateway.cancelPaymentLink(credentials, orderCode, reason);
        } catch (RuntimeException e) {
            log.info("PayOS cancel of order {} failed: {}", orderCode, e.getMessage());
        }
    }

    /** Maps the account to its response; unreadable keys show as not confirmed with "Cần nhập lại khoá PayOS". */
    private PayosAccountResponse toResponse(TeacherPayosAccount account) {
        boolean readable = decrypt(account).isPresent();
        return new PayosAccountResponse(true, readable && account.getWebhookConfirmedAt() != null,
                account.getClientIdLast4(), account.getApiKeyLast4(), account.getChecksumKeyLast4(),
                webhookUrl(account.getWebhookToken()), account.getCreatedAt(), account.getWebhookConfirmedAt(),
                readable ? account.getLastError() : KEYS_UNREADABLE, issues(account.getTeacherId()));
    }

    /** Up to 20 PayOS transactions of the last 60 days that could not be recorded automatically. */
    private List<PayosIssueResponse> issues(Long teacherId) {
        return jdbc.sql("""
                        select t.id, t.transaction_at, t.applied_amount as amount, t.reference, i.invoice_number, s.display_name, t.outcome_note
                        from finance.payos_transactions t
                        join finance.payos_checkouts c on c.id = t.checkout_id
                        left join finance.tuition_invoices i on i.id = c.invoice_id
                        left join identity.students s on s.id = i.student_id
                        where c.teacher_id = ? and c.purpose = 'TUITION_INVOICE' and t.outcome = 'NEEDS_REVIEW'
                          and t.created_at >= now() - interval '60 days'
                        order by t.transaction_at desc limit 20
                        """).param(teacherId)
                .query((rs, i) -> new PayosIssueResponse(rs.getLong("id"), rs.getTimestamp("transaction_at").toInstant(),
                        rs.getLong("amount"), rs.getString("reference"), rs.getString("invoice_number"),
                        rs.getString("display_name"), rs.getString("outcome_note")))
                .list();
    }

    /** Last 4 characters of a key (the whole key when shorter); shared with {@link SystemPayosAccountService}. */
    static String last4(String value) {
        return value.length() <= 4 ? value : value.substring(value.length() - 4);
    }
}
