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

    /**
     * EduScrib's system PayOS keys entered by the admin (trimmed before saving) plus the admin's password, re-checked
     * before anything is verified or saved.
     */
    public record SystemPayosConnectRequest(
            @NotBlank(message = "Nhập Client ID") @Size(max = 100) String clientId,
            @NotBlank(message = "Nhập API Key") @Size(max = 200) String apiKey,
            @NotBlank(message = "Nhập Checksum Key") @Size(max = 200) String checksumKey,
            @NotBlank(message = "Nhập mật khẩu để xác nhận") @Size(max = 200) String currentPassword) {
    }

    /**
     * State of the system PayOS account in effect. source: DATABASE (entered in the app), ENVIRONMENT (eduscrib.payos.*)
     * or NONE. *Last4: last 4 characters of the keys in effect (never the full keys); connectedAt: null for the
     * environment; storedKeysUnreadable: an active database row exists but cannot be decrypted (the source then falls
     * back to the environment or NONE); environmentClientIdLast4: null when the environment keys are not set;
     * openCheckouts: pending, unexpired plan links of the source in effect.
     */
    public record SystemPayosStatusResponse(boolean configured, String source, String clientIdLast4, String apiKeyLast4,
                                            String checksumKeyLast4, Instant connectedAt, Instant webhookConfirmedAt,
                                            String lastError, String webhookUrl, boolean storedKeysUnreadable,
                                            boolean environmentConfigured, String environmentClientIdLast4,
                                            long openCheckouts) {
    }
}
