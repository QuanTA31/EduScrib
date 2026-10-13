package org.example.be.service.finance;

import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.entity.finance.ClassTuitionPolicy;
import org.example.be.entity.finance.EnrollmentTuitionOverride;
import org.example.be.entity.finance.FeeModel;

/**
 * Tuition rule that applies to one student: the class policy with the student's overrides applied
 * (custom fee, absence charging).
 */
public record TuitionTerms(ClassTuitionPolicy policy, Long customFeeAmount, boolean chargesUnexcusedAbsence,
                           boolean chargesExcusedAbsence) {

    /** Combines the class policy with the student's override; null override fields fall back to the policy. */
    public static TuitionTerms of(ClassTuitionPolicy policy, EnrollmentTuitionOverride override) {
        if (override == null) {
            return new TuitionTerms(policy, null, policy.isChargesUnexcusedAbsence(), policy.isChargesExcusedAbsence());
        }
        return new TuitionTerms(policy, override.getCustomFeeAmount(),
                override.getChargesUnexcusedAbsence() != null ? override.getChargesUnexcusedAbsence() : policy.isChargesUnexcusedAbsence(),
                override.getChargesExcusedAbsence() != null ? override.getChargesExcusedAbsence() : policy.isChargesExcusedAbsence());
    }

    /** Fee model of the class policy (the override cannot change it). */
    public FeeModel feeModel() {
        return policy.getFeeModel();
    }

    /** Fee per month / per session / per package for this student. */
    public long feeAmount() {
        return customFeeAmount != null ? customFeeAmount : policy.getFeeAmount();
    }

    /** Whether an attendance counts as a taught (billable or package-consuming) session. */
    public boolean isCharged(SessionAttendance.Status status) {
        return switch (status) {
            case PRESENT, LATE -> true;
            case ABSENT_UNEXCUSED -> chargesUnexcusedAbsence;
            case ABSENT_EXCUSED -> chargesExcusedAbsence;
        };
    }
}
