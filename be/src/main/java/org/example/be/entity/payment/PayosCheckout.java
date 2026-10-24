package org.example.be.entity.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

/** A PayOS payment link for a tuition invoice (teacher's PayOS) or a plan payment (EduScrib's PayOS). */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "payos_checkouts")
public class PayosCheckout extends BaseEntity {

    public enum Purpose { TUITION_INVOICE, SUBSCRIPTION }

    public enum Status { PENDING, PAID, CANCELLED, EXPIRED, NEEDS_REVIEW }

    /** Globally unique PayOS order code from finance.payos_order_code_seq. */
    @Column(name = "order_code", nullable = false)
    private Long orderCode;

    /** Random token used as ?ref= of the return/cancel URL. */
    @Column(name = "public_token", nullable = false, length = 64)
    private String publicToken;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Purpose purpose;

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "invoice_id")
    private Long invoiceId;

    @Column(name = "subscription_payment_id")
    private Long subscriptionPaymentId;

    @Column(nullable = false)
    private long amount;

    /**
     * Money counted for this link (applied or flagged for review) = max(webhookAmountTotal, reconciledAmountPaid): a
     * webhook and a reconciliation may report the same transfer, so the two sources are never added together.
     */
    @Column(name = "amount_received", nullable = false)
    private long amountReceived;

    /** Sum of the distinct bank transfers reported by webhooks. */
    @Column(name = "webhook_amount_total", nullable = false)
    private long webhookAmountTotal;

    /** Highest paid total (amountPaid) reported by reconciliation (GET payment-request). */
    @Column(name = "reconciled_amount_paid", nullable = false)
    private long reconciledAmountPaid;

    @Column(nullable = false, length = 25)
    private String description;

    @Column(name = "payment_link_id", length = 64)
    private String paymentLinkId;

    @Column(name = "checkout_url", length = 500)
    private String checkoutUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "checkout_status", nullable = false, length = 20)
    private Status checkoutStatus = Status.PENDING;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    /** Last reconciliation with PayOS (throttles the public status endpoint). */
    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "review_note", length = 500)
    private String reviewNote;

    /** Null when created from the public /pay link. */
    @Column(name = "created_by_user_id")
    private Long createdByUserId;

    /**
     * System PayOS account (finance.system_payos_accounts) a plan link was created with; NULL = environment keys.
     * Tuition links: always NULL (they use the teacher's own account).
     */
    @Column(name = "system_account_id")
    private Long systemAccountId;
}
