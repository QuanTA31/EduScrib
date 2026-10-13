package org.example.be.repository.finance;

import org.example.be.entity.finance.TuitionPayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface TuitionPaymentRepository extends JpaRepository<TuitionPayment, Long> {

    /** Non-voided payments of an invoice in payment order. */
    List<TuitionPayment> findByInvoiceIdAndVoidedAtIsNullOrderByPaidAt(Long invoiceId);

    /** Non-voided payments of several invoices. */
    List<TuitionPayment> findByInvoiceIdInAndVoidedAtIsNull(Collection<Long> invoiceIds);

    /** Sum of the teacher's non-voided payments received in [from, to). */
    @Query("""
            select coalesce(sum(p.amount), 0) from TuitionPayment p
            where p.teacherId = :teacherId and p.voidedAt is null and p.paidAt >= :from and p.paidAt < :to
            """)
    long sumReceived(Long teacherId, Instant from, Instant to);
}
