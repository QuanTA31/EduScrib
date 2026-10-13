package org.example.be.repository.finance;

import org.example.be.entity.finance.TuitionInvoiceLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TuitionInvoiceLineRepository extends JpaRepository<TuitionInvoiceLine, Long> {

    /** Lines of an invoice in display order. */
    List<TuitionInvoiceLine> findByInvoiceIdOrderByDisplayOrder(Long invoiceId);

    /** Deletes all lines of an invoice. */
    @Modifying
    @Query("delete from TuitionInvoiceLine l where l.invoiceId = :invoiceId")
    int deleteByInvoiceId(Long invoiceId);
}
