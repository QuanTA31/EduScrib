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

/** Per-student fee increase (the opposite of {@link EnrollmentDiscount}). */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "enrollment_surcharges")
public class EnrollmentSurcharge extends BaseEntity {

    public enum Type { PERCENTAGE, FIXED_AMOUNT }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "surcharge_type", nullable = false, length = 20)
    private Type surchargeType;

    /** Percent or VND amount depending on the type. */
    @Column(name = "surcharge_value", nullable = false)
    private long surchargeValue;

    @Column(length = 500)
    private String reason;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_until")
    private LocalDate validUntil;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /**
     * Whether the surcharge's validity overlaps the billing period (inclusive dates; open-ended when validUntil is
     * null).
     */
    public boolean overlaps(LocalDate periodStart, LocalDate periodEnd) {
        return !validFrom.isAfter(periodEnd) && (validUntil == null || !validUntil.isBefore(periodStart));
    }
}
