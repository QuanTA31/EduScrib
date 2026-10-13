package org.example.be.repository.finance;

import org.example.be.entity.finance.ClassDiscount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ClassDiscountRepository extends JpaRepository<ClassDiscount, Long> {

    /** Active discounts of a class, newest first. */
    List<ClassDiscount> findByClassIdAndDeletedAtIsNullOrderByValidFromDesc(Long classId);

    /** Discount by id scoped to the owning teacher (tenant check). */
    Optional<ClassDiscount> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);
}
