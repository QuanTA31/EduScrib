package org.example.be.repository.payment;

import jakarta.persistence.LockModeType;
import org.example.be.entity.payment.PayosCheckout;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface PayosCheckoutRepository extends JpaRepository<PayosCheckout, Long> {

    /** Checkout by the ?ref= token of the result page. */
    Optional<PayosCheckout> findByPublicToken(String publicToken);

    /** Checkout by PayOS order code, row-locked (webhook and reconciliation may run concurrently). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from PayosCheckout c where c.orderCode = :orderCode")
    Optional<PayosCheckout> findWithLockByOrderCode(Long orderCode);

    /** Checkout by the ?ref= token, row-locked (the result page reconciles with PayOS). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from PayosCheckout c where c.publicToken = :publicToken")
    Optional<PayosCheckout> findWithLockByPublicToken(String publicToken);

    /** Links of an invoice with the given status, newest first. */
    List<PayosCheckout> findByInvoiceIdAndCheckoutStatusOrderByCreatedAtDesc(Long invoiceId, PayosCheckout.Status status);

    /** Links of a plan payment with the given status, newest first. */
    List<PayosCheckout> findBySubscriptionPaymentIdAndCheckoutStatusOrderByCreatedAtDesc(Long subscriptionPaymentId,
                                                                                        PayosCheckout.Status status);

    /** A teacher's links of one purpose and status. */
    List<PayosCheckout> findByTeacherIdAndPurposeAndCheckoutStatus(Long teacherId, PayosCheckout.Purpose purpose,
                                                                   PayosCheckout.Status status);

    /** Links of one purpose and status created with the given system PayOS account. */
    List<PayosCheckout> findByPurposeAndCheckoutStatusAndSystemAccountId(PayosCheckout.Purpose purpose,
                                                                          PayosCheckout.Status status, Long systemAccountId);

    /** Links of one purpose and status created with the environment PayOS keys (no system account). */
    List<PayosCheckout> findByPurposeAndCheckoutStatusAndSystemAccountIdIsNull(PayosCheckout.Purpose purpose,
                                                                               PayosCheckout.Status status);

    /** Points every plan link of one system PayOS account to another (same PayOS channel, new keys). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update PayosCheckout c set c.systemAccountId = :newId
            where c.purpose = org.example.be.entity.payment.PayosCheckout.Purpose.SUBSCRIPTION and c.systemAccountId = :oldId
            """)
    int reassignSystemAccount(Long oldId, Long newId);

    /** Points every plan link created with the environment keys to a system PayOS account (same PayOS channel). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update PayosCheckout c set c.systemAccountId = :newId
            where c.purpose = org.example.be.entity.payment.PayosCheckout.Purpose.SUBSCRIPTION and c.systemAccountId is null
            """)
    int assignEnvironmentLinksToSystemAccount(Long newId);

    /** Next globally unique PayOS order code. */
    @Query(value = "select nextval('finance.payos_order_code_seq')", nativeQuery = true)
    long nextOrderCode();
}
