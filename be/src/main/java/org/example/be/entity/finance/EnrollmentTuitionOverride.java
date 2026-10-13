package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

/** Per-student override of the class tuition rule; a null column inherits the class value. */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "enrollment_tuition_overrides")
public class EnrollmentTuitionOverride extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "enrollment_id", nullable = false, unique = true)
    private Long enrollmentId;

    /** Replaces the class fee (per month / per session / per package) for this student. */
    @Column(name = "custom_fee_amount")
    private Long customFeeAmount;

    @Column(name = "charges_unexcused_absence")
    private Boolean chargesUnexcusedAbsence;

    @Column(name = "charges_excused_absence")
    private Boolean chargesExcusedAbsence;

    @Column(length = 500)
    private String note;
}
