package com.leaseledger.payment;

import com.stripe.exception.SignatureVerificationException;
import com.stripe.net.Webhook;
import org.springframework.stereotype.Component;

/**
 * Proves a webhook really came from Stripe.
 *
 * The webhook URL is public: anyone can POST "this invoice is paid" to it. Stripe signs
 * each delivery with a secret only Stripe and this server know: an HMAC-SHA256 of a
 * timestamp and the exact request body, sent in the Stripe-Signature header. Recomputing
 * it here proves who sent the request and that the body wasn't changed. The timestamp
 * check rejects an old, captured request being replayed later.
 */
@Component
public class StripeWebhookVerifier {

    /** How old a signed delivery may be, in seconds. Stripe's recommended default. */
    private static final long TOLERANCE_SECONDS = 300;

    private final String secret;

    public StripeWebhookVerifier(PaymentProperties properties) {
        this.secret = properties.stripeWebhookSecret();
    }

    /** @throws InvalidWebhookException if the signature is missing, wrong or too old */
    public void verify(String payload, String signatureHeader) {
        if (secret == null || secret.isBlank()) {
            throw new InvalidWebhookException("Webhook signing secret is not configured");
        }
        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new InvalidWebhookException("Missing Stripe-Signature header");
        }
        try {
            Webhook.Signature.verifyHeader(payload, signatureHeader, secret, TOLERANCE_SECONDS);
        } catch (SignatureVerificationException e) {
            throw new InvalidWebhookException("Invalid Stripe signature");
        }
    }

    public static class InvalidWebhookException extends RuntimeException {
        public InvalidWebhookException(String message) {
            super(message);
        }
    }
}
