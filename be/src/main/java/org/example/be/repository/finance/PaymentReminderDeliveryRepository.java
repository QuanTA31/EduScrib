package org.example.be.repository.finance;

import org.example.be.entity.finance.PaymentReminderDelivery;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface PaymentReminderDeliveryRepository extends JpaRepository<PaymentReminderDelivery, Long> {

    /**
     * Reminders of every invoice the reminder job looks at (same filter as
     * {@link TuitionInvoiceRepository#findOpenWithDueDate()}), newest first; one query instead of one per invoice.
     */
    @Query("""
            select d from PaymentReminderDelivery d
            where d.invoiceId in (
              select i.id from TuitionInvoice i
              where i.dueDate is not null and i.totalAmount > 0
                and i.invoiceStatus in (org.example.be.entity.finance.TuitionInvoice.Status.ISSUED,
                                        org.example.be.entity.finance.TuitionInvoice.Status.PARTIALLY_PAID))
            order by d.sentAt desc
            """)
    List<PaymentReminderDelivery> findForOpenInvoices();
}
