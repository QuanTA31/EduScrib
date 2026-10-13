package org.example.be.controller.payment;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.dto.finance.FinanceDtos.PublicInvoiceResponse;
import org.example.be.dto.payment.PayosDtos.CheckoutResponse;
import org.example.be.dto.payment.PayosDtos.CheckoutStatusResponse;
import org.example.be.dto.payment.PayosDtos.PayosAccountResponse;
import org.example.be.dto.payment.PayosDtos.PayosConnectRequest;
import org.example.be.dto.payment.PayosDtos.WebhookConfirmResponse;
import org.example.be.service.finance.InvoiceService;
import org.example.be.service.payment.PayosCheckoutService;
import org.example.be.service.payment.PayosWebhookService;
import org.example.be.service.payment.TeacherPayosAccountService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** PayOS: teacher's own PayOS account, payment links (student, teacher plan, public page), result page, admin check. */
@RestController
@RequiredArgsConstructor
public class PayosController {

    private final TeacherPayosAccountService accountService;
    private final PayosCheckoutService checkoutService;
    private final PayosWebhookService webhookService;
    private final InvoiceService invoiceService;

    // ----- teacher's PayOS account -----

    /** GET /api/v1/teacher/payos — teacher only; own PayOS connection state (never the full keys). */
    @GetMapping("/api/v1/teacher/payos")
    public PayosAccountResponse status() {
        return accountService.status(currentUserId());
    }

    /**
     * PUT /api/v1/teacher/payos — teacher only; saves the caller's PayOS keys (encrypted) and asks PayOS to confirm the
     * caller's webhook URL.
     */
    @PutMapping("/api/v1/teacher/payos")
    public PayosAccountResponse connect(@Valid @RequestBody PayosConnectRequest request) {
        return accountService.connect(currentUserId(), request);
    }

    /** POST /api/v1/teacher/payos/verify — teacher only; retries the webhook confirmation; 404 if not connected. */
    @PostMapping("/api/v1/teacher/payos/verify")
    public PayosAccountResponse verify() {
        return accountService.verify(currentUserId());
    }

    /** DELETE /api/v1/teacher/payos — teacher only; disconnects PayOS and cancels open tuition links; 404 if not connected. */
    @DeleteMapping("/api/v1/teacher/payos")
    public void disconnect() {
        accountService.disconnect(currentUserId());
    }

    // ----- payment links -----

    /**
     * POST /api/v1/student/invoices/{invoiceId}/payos-checkout — student only; PayOS link for the caller's own issued
     * invoice; 404 if the invoice is another student's, a draft or void.
     */
    @PostMapping("/api/v1/student/invoices/{invoiceId}/payos-checkout")
    public CheckoutResponse studentCheckout(@PathVariable Long invoiceId) {
        return checkoutService.studentInvoiceCheckout(currentUserId(), invoiceId);
    }

    /**
     * POST /api/v1/teacher/billing/requests/{paymentId}/payos-checkout — teacher only; PayOS link (EduScrib account) for
     * the caller's pending plan payment; 404 if it belongs to another teacher or is not pending.
     */
    @PostMapping("/api/v1/teacher/billing/requests/{paymentId}/payos-checkout")
    public CheckoutResponse planCheckout(@PathVariable Long paymentId) {
        return checkoutService.subscriptionCheckout(currentUserId(), paymentId);
    }

    /**
     * GET /api/v1/public/invoice-payments/{token} — public, secured by the unguessable token; invoice of the payment
     * page without internal ids; 404 for an unknown token or a draft/void invoice.
     */
    @GetMapping("/api/v1/public/invoice-payments/{token}")
    public PublicInvoiceResponse publicInvoice(@PathVariable String token) {
        return invoiceService.forPaymentToken(token);
    }

    /** POST /api/v1/public/invoice-payments/{token}/payos-checkout — public; PayOS link for the invoice of the token. */
    @PostMapping("/api/v1/public/invoice-payments/{token}/payos-checkout")
    public CheckoutResponse publicCheckout(@PathVariable String token) {
        return checkoutService.publicInvoiceCheckout(token);
    }

    /**
     * GET /api/v1/public/payos/checkouts/{ref} — public, secured by the unguessable ref; payment result, reconciled with
     * PayOS (never with the query parameters PayOS appends to the return URL); 404 for an unknown ref.
     */
    @GetMapping("/api/v1/public/payos/checkouts/{ref}")
    public CheckoutStatusResponse checkoutStatus(@PathVariable String ref) {
        return checkoutService.status(ref);
    }

    // ----- admin -----

    /** POST /api/v1/admin/payos/confirm-webhook — admin only; registers the system webhook URL with PayOS (audited). */
    @PostMapping("/api/v1/admin/payos/confirm-webhook")
    public WebhookConfirmResponse confirmSystemWebhook() {
        return webhookService.confirmSystemWebhook(currentUserId());
    }

    /** Current user id from the security context (never trusted from the request). */
    private static Long currentUserId() {
        return AuthenticatedUser.currentUserId();
    }
}
