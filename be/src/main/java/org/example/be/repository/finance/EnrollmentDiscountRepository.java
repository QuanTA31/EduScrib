package org.example.be.repository.finance;

import org.example.be.entity.finance.EnrollmentDiscount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EnrollmentDiscountRepository extends JpaRepository<EnrollmentDiscount, Long> {

    /** Active discounts of an enrollment, newest first. */
    List<EnrollmentDiscount> findByEnrollmentIdAndDeletedAtIsNullOrderByValidFromDesc(Long enrollmentId);

    /** Discount by id scoped to the owning teacher (tenant check). */
    Optional<EnrollmentDiscount> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /** Active discounts of several enrollments. */
    List<EnrollmentDiscount> findByEnrollmentIdInAndDeletedAtIsNull(Collection<Long> enrollmentIds);
}
