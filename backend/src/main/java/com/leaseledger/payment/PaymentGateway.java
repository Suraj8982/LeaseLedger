package com.leaseledger.payment;

import java.time.Instant;

/**
 * What the app needs from a payment provider. Only {@link StripePaymentGateway} knows
 * Stripe's SDK; tests use a fake, and another provider (Checkout.com, Telr, Network
 * International) could be added as a second implementation.
 */
public interface PaymentGateway {

    /**
     * @param amountMinor     amount in the currency's smallest unit: fils for AED (100 fils = 1 AED)
     * @param idempotencyKey  the same key returns the same checkout, so a retried request
     *                        never creates a second one
     */
    record CheckoutRequest(
            Long invoiceId,
            long amountMinor,
            String currency,
            String description,
            String customerEmail,
            String successUrl,
            String cancelUrl,
            Instant expiresAt,
            String idempotencyKey) {
    }

    record CheckoutSession(String id, String url, Instant expiresAt) {
    }

    String name();

    CheckoutSession createCheckout(CheckoutRequest request);
}
