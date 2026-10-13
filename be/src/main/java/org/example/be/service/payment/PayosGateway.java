package org.example.be.service.payment;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * PayOS merchant API (payment links, webhook registration). Implemented over HTTP by {@link HttpPayosGateway};
 * mocked in tests. Every method throws {@link PayosException} when PayOS answers with a code other than "00" or the
 * call fails.
 */
public interface PayosGateway {

    ZoneId PAYOS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    DateTimeFormatter PAYOS_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** API keys of one PayOS payment channel (system or a teacher's). */
    record Credentials(String clientId, String apiKey, String checksumKey) {

        /** Never prints the keys (logs, exceptions). */
        @Override
        public String toString() {
            return "Credentials[****]";
        }
    }

    /** Data of a new payment link; expiredAt is sent as unix seconds. */
    record CreateLinkCommand(long orderCode, long amount, String description, String returnUrl, String cancelUrl,
                             Instant expiredAt) {
    }

    record CreatedLink(String paymentLinkId, String checkoutUrl) {
    }

    /**
     * State of a link from GET payment-request. status: PENDING, PROCESSING, PAID, UNDERPAID, CANCELLED, EXPIRED or
     * FAILED; amountPaid: total VND paid so far. Transaction details are not used (not documented by PayOS).
     */
    record LinkInfo(String status, long amount, long amountPaid) {
    }

    /** POST /v2/payment-requests — creates a payment link (signed with the checksum key). */
    CreatedLink createPaymentLink(Credentials credentials, CreateLinkCommand command);

    /** GET /v2/payment-requests/{orderCode} — current state and paid total of a payment link. */
    LinkInfo getPaymentLink(Credentials credentials, long orderCode);

    /** POST /v2/payment-requests/{orderCode}/cancel — cancels an unpaid link. */
    void cancelPaymentLink(Credentials credentials, long orderCode, String reason);

    /** POST /confirm-webhook — registers the webhook URL; PayOS calls it once and requires a 2xx answer. */
    void confirmWebhook(Credentials credentials, String webhookUrl);

    /**
     * Parses PayOS's transaction time ("yyyy-MM-dd HH:mm:ss" in Vietnam time, or ISO with offset); now when blank or
     * unreadable.
     */
    static Instant parseTransactionTime(String value) {
        if (value == null || value.isBlank()) {
            return Instant.now();
        }
        String text = value.trim();
        try {
            return LocalDateTime.parse(text, PAYOS_DATE_TIME).atZone(PAYOS_ZONE).toInstant();
        } catch (DateTimeParseException ignored) {
            // try the ISO forms below
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException ignored) {
            // try a local ISO date-time below
        }
        try {
            return LocalDateTime.parse(text).atZone(PAYOS_ZONE).toInstant();
        } catch (DateTimeParseException e) {
            return Instant.now();
        }
    }
}
