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
import java.time.LocalDate;

@Getter
@Setter
@Entity
@Table(schema = "finance", name = "tuition_invoices")
public class TuitionInvoice extends BaseEntity {

    public enum Status { DRAFT, ISSUED, PARTIALLY_PAID, PAID, VOID }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "invoice_number", nullable = false, length = 30)
    private String invoiceNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "fee_model", nullable = false, length = 30)
    private FeeModel feeModel;

    @Column(name = "billing_period_start", nullable = false)
    private LocalDate billingPeriodStart;

    @Column(name = "billing_period_end", nullable = false)
    private LocalDate billingPeriodEnd;

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_status", nullable = false, length = 20)
    private Status invoiceStatus = Status.DRAFT;

    @Column(name = "subtotal_amount", nullable = false)
    private long subtotalAmount;

    @Column(name = "discount_amount", nullable = false)
    private long discountAmount;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "void_reason", length = 500)
    private String voidReason;

    @Column(columnDefinition = "text")
    private String note;

    /** Discount granted when the rest is paid by {@link #earlyDiscountUntil}; frozen when the invoice is issued. */
    @Column(name = "early_discount_amount", nullable = false)
    private long earlyDiscountAmount;

    @Column(name = "early_discount_until")
    private LocalDate earlyDiscountUntil;

    /** Token of the public payment page /pay/{token}; created on demand by the teacher. */
    @Column(name = "public_payment_token", length = 64)
    private String publicPaymentToken;

    /*
     * Reminder state, written only by the reminder job through TuitionInvoiceRepository bulk updates (read-only here so
     * a concurrent save of the invoice never overwrites it with stale values).
     */

    /** When the before-due reminder was sent (sent once per invoice). */
    @Column(name = "before_due_reminded_at", insertable = false, updatable = false)
    private Instant beforeDueRemindedAt;

    /** Overdue reminders sent so far (capped by the teacher's max_overdue_reminders). */
    @Column(name = "overdue_reminder_count", nullable = false, insertable = false, updatable = false)
    private int overdueReminderCount;

    /** When the last overdue reminder was sent. */
    @Column(name = "last_overdue_reminded_at", insertable = false, updatable = false)
    private Instant lastOverdueRemindedAt;
}
