package org.example.be.service.payment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.entity.payment.PayosCheckout;
import org.example.be.entity.payment.TeacherPayosAccount;
import org.example.be.exception.ApiException;
import org.example.be.repository.payment.PayosCheckoutRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Webhooks PayOS sends when a payment link receives money. Order of checks: JSON readable (else 400) → (teacher URL)
 * known token (else 404) → orderCode of a checkout in scope (else 200 no-op, e.g. PayOS's confirm-webhook test call)
 * → signature with the checksum key of the account the checkout belongs to (else 400, nothing recorded) → success
 * code "00" (else 200 no-op) → record the money. The system URL only handles plan checkouts, checked with the keys of
 * the system account stored on the checkout (so links created before the admin changed the keys still verify); a
 * teacher URL only that teacher's tuition checkouts, so a teacher who knows their own checksum key cannot touch anyone
 * else's payments.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayosWebhookService {

    public enum WebhookResult { OK, INVALID_SIGNATURE }

    private final PayosCheckoutRepository checkoutRepository;
    private final PayosCheckoutService checkoutService;
    private final TeacherPayosAccountService accountService;
    private final SystemPayosAccountService systemPayos;
    private final JsonMapper jsonMapper;

    /** Webhook of EduScrib's system PayOS account (plan payments); the key is the one of the checkout's account. */
    @Transactional
    public WebhookResult handleSystem(String body) {
        JsonNode root = parse(body);
        return handle(root, c -> c.getPurpose() == PayosCheckout.Purpose.SUBSCRIPTION,
                c -> systemPayos.credentialsForCheckout(c.getSystemAccountId())
                        .map(PayosGateway.Credentials::checksumKey).orElse(null));
    }

    /** Webhook of one teacher's PayOS account (that teacher's tuition invoices); 404 for an unknown token. */
    @Transactional
    public WebhookResult handleTeacher(String token, String body) {
        JsonNode root = parse(body);
        TeacherPayosAccount account = accountService.findByWebhookToken(token)
                .orElseThrow(() -> ApiException.notFound("webhook PayOS"));
        Long teacherId = account.getTeacherId();
        return handle(root, c -> c.getPurpose() == PayosCheckout.Purpose.TUITION_INVOICE && teacherId.equals(c.getTeacherId()),
                c -> accountService.credentials(teacherId).map(PayosGateway.Credentials::checksumKey).orElse(null));
    }

    /**
     * Shared webhook flow once the checkout scope is known; the checksum key is looked up only after the checkout is
     * found (null key = signature invalid).
     */
    private WebhookResult handle(JsonNode root, Predicate<PayosCheckout> inScope,
                                 Function<PayosCheckout, String> checksumKeyFor) {
        JsonNode data = root.path("data");
        if (!data.isObject()) {
            throw ApiException.badRequest("Dữ liệu webhook không hợp lệ");
        }
        long orderCode = data.path("orderCode").asLong(0);
        Optional<PayosCheckout> found = orderCode <= 0 ? Optional.empty()
                : checkoutRepository.findWithLockByOrderCode(orderCode).filter(inScope);
        if (found.isEmpty()) {
            return WebhookResult.OK;
        }
        if (!PayosSignature.verify(data, root.path("signature").asString(""), checksumKeyFor.apply(found.get()))) {
            log.warn("PayOS webhook with an invalid signature for order {}", orderCode);
            return WebhookResult.INVALID_SIGNATURE;
        }
        // data.code is covered by the signature; the top-level code is not, so it can only make us skip
        if (!"00".equals(root.path("code").asString("00")) || !"00".equals(data.path("code").asString(""))) {
            return WebhookResult.OK;
        }
        checkoutService.applyWebhookTransfer(found.get(), data.path("reference").asString(""),
                data.path("amount").asLong(0), data.path("transactionDateTime").asString(""));
        return WebhookResult.OK;
    }

    /** Parses the raw body; 400 when it is not a JSON object. */
    private JsonNode parse(String body) {
        try {
            JsonNode root = body == null ? null : jsonMapper.readTree(body);
            if (root == null || !root.isObject()) {
                throw ApiException.badRequest("Dữ liệu webhook không hợp lệ");
            }
            return root;
        } catch (JacksonException e) {
            throw ApiException.badRequest("Dữ liệu webhook không hợp lệ");
        }
    }
}
