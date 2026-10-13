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

/** Discount for every student of a class (V8); billed like {@link EnrollmentDiscount}, after per-student discounts. */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "class_discounts")
public class ClassDiscount extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", nullable = false, length = 20)
    private EnrollmentDiscount.Type discountType;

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

    /** Whether the validity overlaps the billing period (inclusive dates; open-ended when validUntil is null). */
    public boolean overlaps(LocalDate periodStart, LocalDate periodEnd) {
        return !validFrom.isAfter(periodEnd) && (validUntil == null || !validUntil.isBefore(periodStart));
    }
}
