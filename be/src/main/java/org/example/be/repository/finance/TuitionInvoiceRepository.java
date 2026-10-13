package org.example.be.repository.finance;

import org.example.be.entity.finance.TuitionInvoice;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TuitionInvoiceRepository extends JpaRepository<TuitionInvoice, Long> {

    /** Invoice by id scoped to the owning teacher (tenant check). */
    Optional<TuitionInvoice> findByIdAndTeacherId(Long id, Long teacherId);

    /** Same as {@link #findByIdAndTeacherId}, row-locked (automatic payments may arrive concurrently). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from TuitionInvoice i where i.id = :id and i.teacherId = :teacherId")
    Optional<TuitionInvoice> findWithLockByIdAndTeacherId(Long id, Long teacherId);

    /** Invoice of a public payment page token. */
    Optional<TuitionInvoice> findByPublicPaymentToken(String publicPaymentToken);

    /** Teacher's invoices optionally filtered by class and status, newest period first. */
    @Query("""
            select i from TuitionInvoice i
            where i.teacherId = :teacherId
              and (:classId is null or i.classId = :classId)
              and (:status is null or i.invoiceStatus = :status)
            order by i.billingPeriodStart desc, i.id desc
            """)
    List<TuitionInvoice> search(Long teacherId, Long classId, TuitionInvoice.Status status);

    /** Same as {@link #search}, limited to billing periods overlapping {@code first}..{@code last} (inclusive). */
    @Query("""
            select i from TuitionInvoice i
            where i.teacherId = :teacherId
              and (:classId is null or i.classId = :classId)
              and (:status is null or i.invoiceStatus = :status)
              and i.billingPeriodStart <= :last and i.billingPeriodEnd >= :first
            order by i.billingPeriodStart desc, i.id desc
            """)
    List<TuitionInvoice> searchOverlapping(Long teacherId, Long classId, TuitionInvoice.Status status,
                                           LocalDate first, LocalDate last);

    /** Whether a non-void invoice already exists for the enrollment and exact period. */
    @Query("""
            select count(i) > 0 from TuitionInvoice i
            where i.enrollmentId = :enrollmentId and i.billingPeriodStart = :start and i.billingPeriodEnd = :end
              and i.invoiceStatus <> org.example.be.entity.finance.TuitionInvoice.Status.VOID
            """)
    boolean existsForPeriod(Long enrollmentId, LocalDate start, LocalDate end);

    /**
     * Whether a non-void, non-package invoice of the enrollment has a period overlapping {@code start}..{@code end}
     * (inclusive) — monthly and per-session periods must not be billed twice.
     */
    @Query("""
            select count(i) > 0 from TuitionInvoice i
            where i.enrollmentId = :enrollmentId and i.billingPeriodStart <= :end and i.billingPeriodEnd >= :start
              and i.invoiceStatus <> org.example.be.entity.finance.TuitionInvoice.Status.VOID
              and i.feeModel <> org.example.be.entity.finance.FeeModel.PREPAID_PACKAGE
            """)
    boolean existsOverlapping(Long enrollmentId, LocalDate start, LocalDate end);

    /** A student's invoices with the given statuses across all teachers, newest period first. */
    List<TuitionInvoice> findByStudentIdAndInvoiceStatusInOrderByBillingPeriodStartDesc(
            Long studentId, Collection<TuitionInvoice.Status> statuses);

    /** Teacher's invoices with the given statuses. */
    List<TuitionInvoice> findByTeacherIdAndInvoiceStatusIn(Long teacherId, Collection<TuitionInvoice.Status> statuses);

    /** Issued or partially paid invoices with a due date and a positive total, across teachers (reminder job). */
    @Query("""
            select i from TuitionInvoice i
            where i.dueDate is not null and i.totalAmount > 0
              and i.invoiceStatus in (org.example.be.entity.finance.TuitionInvoice.Status.ISSUED,
                                      org.example.be.entity.finance.TuitionInvoice.Status.PARTIALLY_PAID)
            """)
    List<TuitionInvoice> findOpenWithDueDate();

    /** Records that the before-due reminder of the invoice was sent (reminder job; the job's invoice is detached). */
    @Modifying(flushAutomatically = true)
    @Query("update TuitionInvoice i set i.beforeDueRemindedAt = :now where i.id = :id")
    int markBeforeDueReminded(Long id, Instant now);

    /** Counts one more overdue reminder of the invoice and stamps its time (reminder job). */
    @Modifying(flushAutomatically = true)
    @Query("""
            update TuitionInvoice i
            set i.overdueReminderCount = i.overdueReminderCount + 1, i.lastOverdueRemindedAt = :now
            where i.id = :id
            """)
    int markOverdueReminded(Long id, Instant now);
}
