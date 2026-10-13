package org.example.be.repository.payment;

import org.example.be.entity.payment.PayosTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayosTransactionRepository extends JpaRepository<PayosTransaction, Long> {

    /** Whether this notification (webhook bank reference or "SYNC:<amountPaid>") was already handled for the checkout. */
    boolean existsByCheckoutIdAndReference(Long checkoutId, String reference);
}
