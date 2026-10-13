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

/**
 * One PayOS notification for a checkout: a webhook (one bank transfer) or a reconciliation (paid total only).
 * appliedAmount is the money this row newly counted; 0 with outcome ALREADY_COUNTED when an earlier row of the other
 * source already covered it.
 */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "payos_transactions")
public class PayosTransaction extends BaseEntity {

    public enum Source { WEBHOOK, SYNC }

    public enum Outcome { APPLIED, NEEDS_REVIEW, ALREADY_COUNTED }

    @Column(name = "checkout_id", nullable = false)
    private Long checkoutId;

    /** Bank reference of a webhook (fallback paymentLinkId:dateTime:amount); "SYNC:<amountPaid>" for reconciliation. */
    @Column(nullable = false, length = 100)
    private String reference;

    /** Transfer amount (webhook) or paid total (reconciliation) as reported by PayOS. */
    @Column(nullable = false)
    private long amount;

    /** Money newly counted by this row (applied to the invoice/plan or flagged for review). */
    @Column(name = "applied_amount", nullable = false)
    private long appliedAmount;

    @Column(name = "transaction_at", nullable = false)
    private Instant transactionAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Source source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Outcome outcome;

    @Column(name = "tuition_payment_id")
    private Long tuitionPaymentId;

    @Column(name = "outcome_note", length = 500)
    private String outcomeNote;
}
