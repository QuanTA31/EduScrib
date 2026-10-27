package org.example.be.service.payment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.auth.security.SecretCipher;
import org.example.be.auth.service.PasswordConfirmation;
import org.example.be.config.EduscribProperties;
import org.example.be.dto.payment.PayosDtos.SystemPayosConnectRequest;
import org.example.be.dto.payment.PayosDtos.SystemPayosStatusResponse;
import org.example.be.dto.payment.PayosDtos.WebhookConfirmResponse;
import org.example.be.entity.payment.PayosCheckout;
import org.example.be.entity.payment.SystemPayosAccount;
import org.example.be.exception.ApiException;
import org.example.be.repository.payment.PayosCheckoutRepository;
import org.example.be.repository.payment.SystemPayosAccountRepository;
import org.example.be.service.audit.AuditLogService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * EduScrib's own PayOS account (plan and storage payments). The admin's keys stored in the database
 * ({@code finance.system_payos_accounts}, encrypted with {@link SecretCipher}) take precedence; the environment keys
 * ({@code eduscrib.payos.*}) are the fallback. Every read goes to the database (no cache), so all instances agree at
 * once. Plan checkouts remember the account they were created with ({@code payos_checkouts.system_account_id}), so
 * webhooks, reconciliation and cancellation of a link always use that link's keys, even after the admin changed them.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemPayosAccountService {

    public static final String SOURCE_DATABASE = "DATABASE";
    public static final String SOURCE_ENVIRONMENT = "ENVIRONMENT";
    public static final String SOURCE_NONE = "NONE";
    /** ProblemDetail code when PayOS rejected the keys being connected (the password was right). */
    public static final String PAYOS_VERIFY_FAILED = "PAYOS_VERIFY_FAILED";

    private final SystemPayosAccountRepository accountRepository;
    private final PayosCheckoutRepository checkoutRepository;
    private final SecretCipher cipher;
    private final PayosGateway gateway;
    private final TransactionTemplate transactions;
    private final JdbcClient jdbc;
    private final AuditLogService auditLogService;
    private final EduscribProperties properties;
    private final PasswordConfirmation passwordConfirmation;

    /**
     * System PayOS configuration in effect.
     *
     * @param accountId   id of the database row; null when the environment keys are used
     * @param credentials decrypted keys
     * @param source      DATABASE or ENVIRONMENT
     */
    public record ActiveConfig(Long accountId, PayosGateway.Credentials credentials, String source) {
    }

    /** Previous source while connecting new keys (row id null = environment). */
    private record PreviousSource(Long accountId, PayosGateway.Credentials credentials, String source,
                                  String clientIdLast4) {
    }

    /**
     * Configuration in effect: the active database row when its keys can be decrypted, otherwise the environment keys
     * when all three are set, otherwise empty (PayOS is not offered for plans).
     */
    @Transactional(readOnly = true)
    public Optional<ActiveConfig> active() {
        Optional<ActiveConfig> stored = accountRepository.findFirstByRetiredAtIsNull()
                .flatMap(account -> decrypt(account).map(c -> new ActiveConfig(account.getId(), c, SOURCE_DATABASE)));
        if (stored.isPresent()) {
            return stored;
        }
        return environmentCredentials().map(c -> new ActiveConfig(null, c, SOURCE_ENVIRONMENT));
    }

    /** Whether plans can be paid through PayOS (a configuration is in effect). */
    @Transactional(readOnly = true)
    public boolean configured() {
        return active().isPresent();
    }

    /**
     * Keys of the account a plan checkout was created with: null = the environment keys (when set); otherwise the
     * database row's keys, empty once erased or when they cannot be decrypted.
     */
    @Transactional(readOnly = true)
    public Optional<PayosGateway.Credentials> credentialsForCheckout(Long systemAccountId) {
        if (systemAccountId == null) {
            return environmentCredentials();
        }
        return accountRepository.findById(systemAccountId)
                .filter(account -> account.getKeysErasedAt() == null)
                .flatMap(this::decrypt);
    }

    /** Public webhook URL of the system account: {webhook-base-url}/api/v1/public/payos/webhooks/system. */
    public String webhookUrl() {
        return properties.payosWebhookBaseUrl() + "/api/v1/public/payos/webhooks/system";
    }

    /** State of the configuration in effect for the admin screen (never the full keys). */
    @Transactional(readOnly = true)
    public SystemPayosStatusResponse status() {
        Optional<SystemPayosAccount> row = accountRepository.findFirstByRetiredAtIsNull();
        boolean readable = row.flatMap(this::decrypt).isPresent();
        boolean unreadable = row.isPresent() && !readable;
        Optional<PayosGateway.Credentials> env = environmentCredentials();
        String envClientLast4 = env.map(c -> TeacherPayosAccountService.last4(c.clientId())).orElse(null);
        String url = webhookUrl();
        if (readable) {
            SystemPayosAccount account = row.get();
            return new SystemPayosStatusResponse(true, SOURCE_DATABASE, account.getClientIdLast4(), account.getApiKeyLast4(),
                    account.getChecksumKeyLast4(), account.getCreatedAt(), account.getWebhookConfirmedAt(),
                    account.getLastError(), url, false, env.isPresent(), envClientLast4, openCheckouts(account.getId()));
        }
        String lastError = unreadable ? TeacherPayosAccountService.KEYS_UNREADABLE : null;
        if (env.isPresent()) {
            PayosGateway.Credentials c = env.get();
            return new SystemPayosStatusResponse(true, SOURCE_ENVIRONMENT, envClientLast4,
                    TeacherPayosAccountService.last4(c.apiKey()), TeacherPayosAccountService.last4(c.checksumKey()),
                    null, null, lastError, url, unreadable, true, envClientLast4, openCheckouts(null));
        }
        return new SystemPayosStatusResponse(false, SOURCE_NONE, null, null, null, null, null, lastError, url, unreadable,
                false, null, 0);
    }

    /**
     * Connects new system PayOS keys. Not one transaction on purpose: (1) the admin's password is re-checked (its
     * failure counter commits on its own); (2) PayOS confirms the system webhook URL with the new keys, outside any
     * transaction — a failure is a 400 and nothing is saved, so wrong keys can never break plan payments; (3) one
     * transaction retires the active row and inserts the new one. Same client id as the previous source (new keys of
     * the same channel): every plan link of the previous source is moved to the new row and the old keys are erased at
     * once. Another channel: pending plan links of the previous source are cancelled locally, the old row keeps its
     * keys (erased by the retention job) so late webhooks/reconciliation are still recorded; (4) after commit those
     * links are cancelled at PayOS with the old keys (best-effort). An old row whose keys cannot be decrypted (server
     * secret changed) has its pending plan links cancelled locally only — they could never be verified. Audited
     * without keys.
     *
     * @throws ApiException 400 wrong password or PayOS verification failed; 423 temporarily locked; 409 when another
     *                      connection was saved at the same time
     */
    public SystemPayosStatusResponse connect(Long adminId, SystemPayosConnectRequest request) {
        passwordConfirmation.require(adminId, request.currentPassword());
        PayosGateway.Credentials credentials = new PayosGateway.Credentials(request.clientId().trim(),
                request.apiKey().trim(), request.checksumKey().trim());
        try {
            gateway.confirmWebhook(credentials, webhookUrl());
        } catch (PayosException e) {
            log.info("System PayOS key verification failed: {}", e.getCode());
            throw new ApiException(HttpStatus.BAD_REQUEST, "Không xác minh được với PayOS: " + e.getDesc(), PAYOS_VERIFY_FAILED);
        }
        List<Long> orphanedOrders = new ArrayList<>();
        AtomicReference<PayosGateway.Credentials> oldCredentials = new AtomicReference<>();
        try {
            transactions.executeWithoutResult(tx -> {
                Instant now = Instant.now();
                SystemPayosAccount old = accountRepository.findLockedActive().orElse(null);
                PreviousSource previous = previousSource(old);
                boolean sameChannel = previous != null && previous.credentials().clientId().equals(credentials.clientId());
                if (old != null) {
                    old.setRetiredAt(now);
                    old.setRetiredByUserId(adminId);
                    // flush before the insert: the partial unique index allows a single active row
                    accountRepository.saveAndFlush(old);
                }
                SystemPayosAccount created = new SystemPayosAccount();
                created.setClientIdEncrypted(cipher.encrypt(credentials.clientId()));
                created.setApiKeyEncrypted(cipher.encrypt(credentials.apiKey()));
                created.setChecksumKeyEncrypted(cipher.encrypt(credentials.checksumKey()));
                created.setClientIdLast4(TeacherPayosAccountService.last4(credentials.clientId()));
                created.setApiKeyLast4(TeacherPayosAccountService.last4(credentials.apiKey()));
                created.setChecksumKeyLast4(TeacherPayosAccountService.last4(credentials.checksumKey()));
                created.setWebhookConfirmedAt(now);
                created.setConnectedByUserId(adminId);
                created = accountRepository.saveAndFlush(created);
                Long newId = created.getId();
                int cancelled = 0;
                if (old != null && (previous == null || !old.getId().equals(previous.accountId()))) {
                    // The old row's keys cannot be read: its pending links can never be verified or reconciled, so
                    // close them locally (no PayOS call is possible without the keys)
                    for (PayosCheckout checkout : pendingLinks(old.getId())) {
                        checkout.setCheckoutStatus(PayosCheckout.Status.CANCELLED);
                        cancelled++;
                    }
                }
                if (sameChannel) {
                    if (old != null) {
                        eraseKeys(old, now);
                    }
                    if (previous.accountId() != null) {
                        checkoutRepository.reassignSystemAccount(previous.accountId(), newId);
                    } else {
                        checkoutRepository.assignEnvironmentLinksToSystemAccount(newId);
                    }
                } else if (previous != null) {
                    oldCredentials.set(previous.credentials());
                    for (PayosCheckout checkout : pendingLinks(previous.accountId())) {
                        checkout.setCheckoutStatus(PayosCheckout.Status.CANCELLED);
                        orphanedOrders.add(checkout.getOrderCode());
                    }
                    cancelled += orphanedOrders.size();
                }
                Map<String, Object> newValues = new LinkedHashMap<>();
                newValues.put("clientIdLast4", created.getClientIdLast4());
                newValues.put("sameChannel", sameChannel);
                newValues.put("cancelledLinks", cancelled);
                auditLogService.record(adminId, null, "SYSTEM_PAYOS_CONNECTED", "system_payos_accounts", newId,
                        previous == null ? null : Map.of("source", previous.source(), "clientIdLast4", previous.clientIdLast4()),
                        newValues);
            });
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("Cấu hình PayOS vừa được thay đổi, vui lòng tải lại trang");
        }
        if (oldCredentials.get() != null) {
            orphanedOrders.forEach(orderCode -> cancelQuietly(oldCredentials.get(), orderCode, "EduScrib đổi tài khoản PayOS"));
        }
        return transactions.execute(tx -> status());
    }

    /**
     * Disconnects the system PayOS account entered in the app: the row is retired (keys kept a few days for late
     * webhooks), its pending plan links are cancelled locally and — after commit — at PayOS (best-effort). The
     * configuration then falls back to the environment keys or to none. Audited.
     *
     * @throws ApiException 404 when no database row is active; 400 wrong password; 423 temporarily locked
     */
    public SystemPayosStatusResponse disconnect(Long adminId, String password) {
        passwordConfirmation.require(adminId, password);
        List<Long> orphanedOrders = new ArrayList<>();
        AtomicReference<PayosGateway.Credentials> oldCredentials = new AtomicReference<>();
        transactions.executeWithoutResult(tx -> {
            SystemPayosAccount account = accountRepository.findLockedActive()
                    .orElseThrow(() -> ApiException.notFound("kết nối PayOS"));
            decrypt(account).ifPresent(oldCredentials::set);
            account.setRetiredAt(Instant.now());
            account.setRetiredByUserId(adminId);
            for (PayosCheckout checkout : pendingLinks(account.getId())) {
                checkout.setCheckoutStatus(PayosCheckout.Status.CANCELLED);
                orphanedOrders.add(checkout.getOrderCode());
            }
            auditLogService.record(adminId, null, "SYSTEM_PAYOS_DISCONNECTED", "system_payos_accounts", account.getId(),
                    Map.of("clientIdLast4", account.getClientIdLast4()),
                    Map.of("cancelledLinks", orphanedOrders.size(),
                            "fallback", properties.payosConfigured() ? SOURCE_ENVIRONMENT : SOURCE_NONE));
        });
        if (oldCredentials.get() != null) {
            orphanedOrders.forEach(orderCode -> cancelQuietly(oldCredentials.get(), orderCode, "EduScrib ngắt kết nối PayOS"));
        }
        return transactions.execute(tx -> status());
    }

    /**
     * Registers the system webhook URL with PayOS again using the configuration in effect (PayOS calls it once; the
     * call runs outside any transaction). A database row stores the outcome (success time, or the last error); the
     * outcome never turns PayOS on or off since the keys were verified when saved. Audited.
     *
     * @throws ApiException 400 when no system PayOS configuration is in effect
     */
    public WebhookConfirmResponse confirmWebhook(Long adminId) {
        ActiveConfig config = active().orElseThrow(() -> ApiException.badRequest("Chưa cấu hình PayOS hệ thống"));
        String url = webhookUrl();
        WebhookConfirmResponse response;
        String error = null;
        try {
            gateway.confirmWebhook(config.credentials(), url);
            response = new WebhookConfirmResponse(true, url, "Đã xác minh webhook PayOS hệ thống");
        } catch (PayosException e) {
            error = "Không xác minh được webhook: " + e.getDesc();
            response = new WebhookConfirmResponse(false, url, error);
        }
        boolean confirmed = response.confirmed();
        String lastError = error == null ? null : error.length() > 500 ? error.substring(0, 500) : error;
        transactions.executeWithoutResult(tx -> {
            if (config.accountId() != null) {
                accountRepository.findById(config.accountId()).ifPresent(account -> {
                    if (confirmed) {
                        account.setWebhookConfirmedAt(Instant.now());
                        account.setLastError(null);
                    } else {
                        account.setLastError(lastError);
                    }
                });
            }
            boolean stored = config.accountId() != null;
            auditLogService.record(adminId, null, "PAYOS_WEBHOOK_CONFIRMED", stored ? "system_payos_accounts" : "users",
                    stored ? config.accountId() : adminId, null,
                    Map.of("webhookUrl", url, "confirmed", confirmed, "source", config.source()));
        });
        return response;
    }

    /**
     * Source in effect before a new connection: the old database row when its keys can be read, otherwise the
     * environment keys when set, otherwise null.
     */
    private PreviousSource previousSource(SystemPayosAccount old) {
        Optional<PayosGateway.Credentials> oldKeys = old == null ? Optional.empty() : decrypt(old);
        if (oldKeys.isPresent()) {
            return new PreviousSource(old.getId(), oldKeys.get(), SOURCE_DATABASE, old.getClientIdLast4());
        }
        return environmentCredentials()
                .map(c -> new PreviousSource(null, c, SOURCE_ENVIRONMENT, TeacherPayosAccountService.last4(c.clientId())))
                .orElse(null);
    }

    /** Pending plan links of a system account (null = created with the environment keys). */
    private List<PayosCheckout> pendingLinks(Long systemAccountId) {
        return systemAccountId == null
                ? checkoutRepository.findByPurposeAndCheckoutStatusAndSystemAccountIdIsNull(PayosCheckout.Purpose.SUBSCRIPTION,
                        PayosCheckout.Status.PENDING)
                : checkoutRepository.findByPurposeAndCheckoutStatusAndSystemAccountId(PayosCheckout.Purpose.SUBSCRIPTION,
                        PayosCheckout.Status.PENDING, systemAccountId);
    }

    /** Pending, unexpired plan links of a system account (null = environment keys). */
    private long openCheckouts(Long systemAccountId) {
        String base = """
                select count(*) from finance.payos_checkouts
                where purpose = 'SUBSCRIPTION' and checkout_status = 'PENDING' and expires_at > now() and\s""";
        return systemAccountId == null
                ? jdbc.sql(base + "system_account_id is null").query(Long.class).single()
                : jdbc.sql(base + "system_account_id = ?").param(systemAccountId).query(Long.class).single();
    }

    /** Erases the encrypted keys of a retired row (its links now use another row). */
    private static void eraseKeys(SystemPayosAccount account, Instant now) {
        account.setClientIdEncrypted(null);
        account.setApiKeyEncrypted(null);
        account.setChecksumKeyEncrypted(null);
        account.setKeysErasedAt(now);
    }

    /** Environment keys (eduscrib.payos.*) when all three are set. */
    private Optional<PayosGateway.Credentials> environmentCredentials() {
        if (!properties.payosConfigured()) {
            return Optional.empty();
        }
        EduscribProperties.Payos payos = properties.payos();
        return Optional.of(new PayosGateway.Credentials(payos.clientId(), payos.apiKey(), payos.checksumKey()));
    }

    /** Decrypts the keys of a row; empty when erased or unreadable (e.g. the server secret changed). */
    private Optional<PayosGateway.Credentials> decrypt(SystemPayosAccount account) {
        if (account.getKeysErasedAt() != null || account.getClientIdEncrypted() == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(new PayosGateway.Credentials(cipher.decrypt(account.getClientIdEncrypted()),
                    cipher.decrypt(account.getApiKeyEncrypted()), cipher.decrypt(account.getChecksumKeyEncrypted())));
        } catch (RuntimeException e) {
            log.warn("System PayOS keys of account {} cannot be decrypted", account.getId());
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
}
