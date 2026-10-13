package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.LocalDate;

/** Class tuition rule, versioned by effective dates (a change = new row). */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "class_tuition_policies")
public class ClassTuitionPolicy extends BaseEntity {

    public enum DiscountType { PERCENTAGE, FIXED_AMOUNT }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Enumerated(EnumType.STRING)
    @Column(name = "fee_model", nullable = false, length = 30)
    private FeeModel feeModel;

    @Column(name = "fee_amount", nullable = false)
    private long feeAmount;

    @Column(name = "package_session_count")
    private Integer packageSessionCount;

    @Column(name = "charges_unexcused_absence", nullable = false)
    private boolean chargesUnexcusedAbsence;

    @Column(name = "charges_excused_absence", nullable = false)
    private boolean chargesExcusedAbsence;

    @Column(name = "billing_day_of_month")
    private Short billingDayOfMonth;

    @Column(name = "payment_due_days", nullable = false)
    private int paymentDueDays = 7;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_until")
    private LocalDate effectiveUntil;

    /** Early-payment discount: paying in full within {@code earlyDiscountDays} after issue earns it (all three or none). */
    @Enumerated(EnumType.STRING)
    @Column(name = "early_discount_type", length = 20)
    private DiscountType earlyDiscountType;

    @Column(name = "early_discount_value")
    private Long earlyDiscountValue;

    @Column(name = "early_discount_days")
    private Integer earlyDiscountDays;
}
