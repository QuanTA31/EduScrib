package org.example.be.repository.finance;

import org.example.be.entity.finance.EnrollmentTuitionOverride;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EnrollmentTuitionOverrideRepository extends JpaRepository<EnrollmentTuitionOverride, Long> {

    /** The per-student tuition override of an enrollment, if any. */
    Optional<EnrollmentTuitionOverride> findByEnrollmentId(Long enrollmentId);

    /** Overrides of several enrollments. */
    List<EnrollmentTuitionOverride> findByEnrollmentIdIn(Collection<Long> enrollmentIds);
}
