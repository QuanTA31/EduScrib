package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;
import java.time.LocalDate;

/** Ledger entry of a manual +/- session correction; billed once (applied_to_invoice_id). */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "session_count_adjustments")
public class SessionCountAdjustment extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    @Column(name = "adjustment_count", nullable = false)
    private int adjustmentCount;

    /** Price of one added/removed session; null = the per-session fee (not used by prepaid packages). */
    @Column(name = "unit_amount")
    private Long unitAmount;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "effective_date", nullable = false)
    private LocalDate effectiveDate;

    @Column(name = "related_session_id")
    private Long relatedSessionId;

    @Column(name = "applied_to_invoice_id")
    private Long appliedToInvoiceId;

    @Column(name = "created_by_user_id", nullable = false)
    private Long createdByUserId;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
