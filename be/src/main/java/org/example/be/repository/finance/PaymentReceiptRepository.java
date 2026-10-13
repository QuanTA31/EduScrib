package org.example.be.repository.finance;

import org.example.be.entity.finance.PaymentReceipt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface PaymentReceiptRepository extends JpaRepository<PaymentReceipt, Long> {

    /** Receipts issued for the given payments. */
    List<PaymentReceipt> findByPaymentIdIn(Collection<Long> paymentIds);
}
