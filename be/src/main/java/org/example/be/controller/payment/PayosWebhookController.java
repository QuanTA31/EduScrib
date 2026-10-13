package org.example.be.controller.payment;

import lombok.RequiredArgsConstructor;
import org.example.be.service.payment.PayosWebhookService;
import org.example.be.service.payment.PayosWebhookService.WebhookResult;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Webhooks called by PayOS (public; trust comes from the HMAC signature checked in {@link PayosWebhookService}). The
 * raw body is kept as a string because the signature covers every field of {@code data}.
 */
@RestController
@RequiredArgsConstructor
public class PayosWebhookController {

    private final PayosWebhookService webhookService;

    /**
     * POST /api/v1/public/payos/webhooks/system — PayOS (EduScrib account, plan payments); 200 {"success":true}, 400 for
     * broken JSON or a wrong signature on a known order.
     */
    @PostMapping("/api/v1/public/payos/webhooks/system")
    public ResponseEntity<Map<String, Boolean>> system(@RequestBody(required = false) String body) {
        return answer(webhookService.handleSystem(body));
    }

    /**
     * POST /api/v1/public/payos/webhooks/teachers/{webhookToken} — PayOS (one teacher's account, tuition); 404 for an
     * unknown token, otherwise as the system webhook.
     */
    @PostMapping("/api/v1/public/payos/webhooks/teachers/{webhookToken}")
    public ResponseEntity<Map<String, Boolean>> teacher(@PathVariable String webhookToken,
                                                        @RequestBody(required = false) String body) {
        return answer(webhookService.handleTeacher(webhookToken, body));
    }

    /** 200 {"success":true} when handled (or ignored), 400 {"success":false} for an invalid signature. */
    private static ResponseEntity<Map<String, Boolean>> answer(WebhookResult result) {
        return result == WebhookResult.OK
                ? ResponseEntity.ok(Map.of("success", true))
                : ResponseEntity.badRequest().body(Map.of("success", false));
    }
}
