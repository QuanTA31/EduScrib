package org.example.be.repository.finance;

import org.example.be.entity.finance.EnrollmentSurcharge;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EnrollmentSurchargeRepository extends JpaRepository<EnrollmentSurcharge, Long> {

    /** Active surcharges of an enrollment, newest first. */
    List<EnrollmentSurcharge> findByEnrollmentIdAndDeletedAtIsNullOrderByValidFromDesc(Long enrollmentId);

    /** Active surcharges of several enrollments. */
    List<EnrollmentSurcharge> findByEnrollmentIdInAndDeletedAtIsNull(Collection<Long> enrollmentIds);

    /** Surcharge by id scoped to the owning teacher (tenant check). */
    Optional<EnrollmentSurcharge> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);
}
