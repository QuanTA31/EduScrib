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
@Table(schema = "finance", name = "enrollment_discounts")
public class EnrollmentDiscount extends BaseEntity {

    public enum Type { PERCENTAGE, FIXED_AMOUNT, FREE_SESSIONS }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", nullable = false, length = 20)
    private Type discountType;

    /** Percent, VND amount, or number of free sessions depending on the type. */
    @Column(name = "discount_value", nullable = false)
    private long discountValue;

    @Column(length = 500)
    private String reason;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /**
     * Whether the discount's validity overlaps the billing period (inclusive dates; open-ended when validUntil is
     * null).
     */
    public boolean overlaps(LocalDate periodStart, LocalDate periodEnd) {
        return !validFrom.isAfter(periodEnd) && (validUntil == null || !validUntil.isBefore(periodStart));
    }
}
