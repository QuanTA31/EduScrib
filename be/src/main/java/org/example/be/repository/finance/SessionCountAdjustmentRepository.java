package org.example.be.repository.finance;

import org.example.be.entity.finance.SessionCountAdjustment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SessionCountAdjustmentRepository extends JpaRepository<SessionCountAdjustment, Long> {

    /** Active session adjustments of an enrollment, newest first. */
    List<SessionCountAdjustment> findByEnrollmentIdAndDeletedAtIsNullOrderByEffectiveDateDesc(Long enrollmentId);

    /** Active adjustments not yet billed and effective on or before the given date. */
    List<SessionCountAdjustment> findByEnrollmentIdAndAppliedToInvoiceIdIsNullAndDeletedAtIsNullAndEffectiveDateLessThanEqual(
            Long enrollmentId, LocalDate upTo);

    /** Adjustment by id scoped to the owning teacher (tenant check). */
    Optional<SessionCountAdjustment> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /** Active, not yet billed adjustments of several enrollments. */
    List<SessionCountAdjustment> findByEnrollmentIdInAndAppliedToInvoiceIdIsNullAndDeletedAtIsNull(Collection<Long> enrollmentIds);

    /** Active adjustments currently billed on the invoice. */
    List<SessionCountAdjustment> findByAppliedToInvoiceIdAndDeletedAtIsNull(Long invoiceId);

    /** Detaches adjustments from an invoice that is deleted or voided so they are billed again. */
    @Modifying
    @Query("update SessionCountAdjustment a set a.appliedToInvoiceId = null where a.appliedToInvoiceId = :invoiceId")
    int releaseFromInvoice(Long invoiceId);
}
