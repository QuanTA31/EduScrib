package org.example.be.repository.finance;

import org.example.be.entity.finance.ClassTuitionPolicy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ClassTuitionPolicyRepository extends JpaRepository<ClassTuitionPolicy, Long> {

    /** All policy versions of a class, newest effective date first. */
    List<ClassTuitionPolicy> findByClassIdOrderByEffectiveFromDesc(Long classId);

    /** Policy in force on the given date. */
    @Query("""
            select p from ClassTuitionPolicy p
            where p.classId = :classId and p.effectiveFrom <= :date
              and (p.effectiveUntil is null or p.effectiveUntil >= :date)
            order by p.effectiveFrom desc limit 1
            """)
    Optional<ClassTuitionPolicy> findEffective(Long classId, LocalDate date);

    /** The policy version with the latest effective date (fallback when none covers a date). */
    Optional<ClassTuitionPolicy> findFirstByClassIdOrderByEffectiveFromDesc(Long classId);

    /** Every policy version of the given classes, newest effective date first (batch loading for lists). */
    List<ClassTuitionPolicy> findByClassIdInOrderByEffectiveFromDesc(Collection<Long> classIds);
}
