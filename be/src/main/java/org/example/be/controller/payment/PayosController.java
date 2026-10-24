package org.example.be.controller.payment;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.auth.dto.AuthDtos.PasswordConfirmationRequest;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.dto.finance.FinanceDtos.PublicInvoiceResponse;
import org.example.be.dto.payment.PayosDtos.CheckoutResponse;
import org.example.be.dto.payment.PayosDtos.CheckoutStatusResponse;
import org.example.be.dto.payment.PayosDtos.PayosAccountResponse;
import org.example.be.dto.payment.PayosDtos.PayosConnectRequest;
import org.example.be.dto.payment.PayosDtos.SystemPayosConnectRequest;
import org.example.be.dto.payment.PayosDtos.SystemPayosStatusResponse;
import org.example.be.dto.payment.PayosDtos.WebhookConfirmResponse;
import org.example.be.service.finance.InvoiceService;
import org.example.be.service.payment.PayosCheckoutService;
import org.example.be.service.payment.SystemPayosAccountService;
import org.example.be.service.payment.TeacherPayosAccountService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * PayOS: teacher's own PayOS account, payment links (student, teacher plan, public page), result page, and the admin's
 * system PayOS account (plan payments).
 */
@RestController
@RequiredArgsConstructor
public class PayosController {

    private final TeacherPayosAccountService accountService;
    private final PayosCheckoutService checkoutService;
    private final SystemPayosAccountService systemPayos;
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

    /** GET /api/v1/admin/payos/system-account — admin only; system PayOS configuration in effect (never the full keys). */
    @GetMapping("/api/v1/admin/payos/system-account")
    public SystemPayosStatusResponse systemAccount() {
        return systemPayos.status();
    }

    /**
     * PUT /api/v1/admin/payos/system-account — admin only; re-checks the admin's password, verifies the new keys with
     * PayOS (confirm-webhook) and only then saves them (encrypted, audited); 400 on a wrong password or a failed
     * verification, 423 while locked.
     */
    @PutMapping("/api/v1/admin/payos/system-account")
    public SystemPayosStatusResponse connectSystemAccount(@Valid @RequestBody SystemPayosConnectRequest request) {
        return systemPayos.connect(currentUserId(), request);
    }

    /**
     * POST /api/v1/admin/payos/system-account/disconnect — admin only; re-checks the password, retires the keys entered
     * in the app (falls back to the environment keys) and cancels their open plan links; 404 if none is stored.
     */
    @PostMapping("/api/v1/admin/payos/system-account/disconnect")
    public SystemPayosStatusResponse disconnectSystemAccount(@Valid @RequestBody PasswordConfirmationRequest request) {
        return systemPayos.disconnect(currentUserId(), request.currentPassword());
    }

    /**
     * POST /api/v1/admin/payos/confirm-webhook — admin only; registers the system webhook URL with PayOS using the
     * configuration in effect (audited); 400 when none is configured.
     */
    @PostMapping("/api/v1/admin/payos/confirm-webhook")
    public WebhookConfirmResponse confirmSystemWebhook() {
        return systemPayos.confirmWebhook(currentUserId());
    }

    /** Current user id from the security context (never trusted from the request). */
    private static Long currentUserId() {
        return AuthenticatedUser.currentUserId();
    }
}
