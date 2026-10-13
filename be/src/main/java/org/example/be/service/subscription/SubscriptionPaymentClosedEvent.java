package org.example.be.service.subscription;

/**
 * Published inside the transaction that closes a plan payment by hand (teacher cancels, admin confirms or rejects) so
 * the payment module can cancel an open PayOS link without subscription depending on payment.
 */
public record SubscriptionPaymentClosedEvent(Long paymentId) {
}
