package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "finance", name = "tuition_payments")
public class TuitionPayment extends BaseEntity {

    /** PAYOS: recorded automatically from a PayOS webhook/reconciliation (never entered by hand). */
    public enum Method { BANK_TRANSFER, CASH, OTHER, PAYOS }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Column(nullable = false)
    private long amount;

    @Column(name = "paid_at", nullable = false)
    private Instant paidAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 20)
    private Method paymentMethod;

    @Column(name = "transaction_reference", length = 100)
    private String transactionReference;

    @Column(length = 500)
    private String note;

    @Column(name = "recorded_by_user_id", nullable = false)
    private Long recordedByUserId;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "void_reason", length = 500)
    private String voidReason;
}
