package org.example.be.dto.payment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class PayosDtos {

    /** Holder of nested DTO records; not instantiable. */
    private PayosDtos() {
    }

    /** The teacher's PayOS keys from my.payos.vn (trimmed before saving). */
    public record PayosConnectRequest(
            @NotBlank(message = "Nhập Client ID") @Size(max = 100) String clientId,
            @NotBlank(message = "Nhập API Key") @Size(max = 200) String apiKey,
            @NotBlank(message = "Nhập Checksum Key") @Size(max = 200) String checksumKey) {
    }

    /**
     * Connection state of the teacher's PayOS account; keys are never returned, only their last 4 characters.
     * issues: up to 20 PayOS transactions of the last 60 days that could not be recorded automatically.
     */
    public record PayosAccountResponse(boolean connected, boolean webhookConfirmed, String clientIdLast4,
                                       String apiKeyLast4, String checksumKeyLast4, String webhookUrl,
                                       Instant connectedAt, Instant webhookConfirmedAt, String lastError,
                                       List<PayosIssueResponse> issues) {
    }

    public record PayosIssueResponse(Long transactionId, Instant transactionAt, long amount, String reference,
                                     String invoiceNumber, String studentName, String note) {
    }

    /** Where to send the payer (PayOS checkout page) and the ref of the result page. */
    public record CheckoutResponse(String checkoutUrl, long amount, Instant expiresAt, String ref) {
    }

    /**
     * Result page data. status: PENDING, PAID, CANCELLED, EXPIRED or NEEDS_REVIEW; returnPath: app page to go back to.
     * No internal ids.
     */
    public record CheckoutStatusResponse(String ref, String purpose, String status, long amount, long amountReceived,
                                         String title, String returnPath, Instant paidAt) {
    }

    /** Public payment page URL of an invoice ({app-url}/pay/{token}). */
    public record PaymentLinkResponse(String url) {
    }

    public record WebhookConfirmResponse(boolean confirmed, String webhookUrl, String message) {
    }
}
