package com.leaseledger.support;

import com.leaseledger.payment.PaymentGateway;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Primary;

/**
 * Stands in for Stripe when creating checkouts. Like Stripe, the same idempotency key
 * returns the same session. Webhooks are not faked: tests sign them with the test secret
 * and they go through the real signature verification.
 */
@Primary
public class FakePaymentGateway implements PaymentGateway {

    private final Map<String, CheckoutSession> byIdempotencyKey = new HashMap<>();
    private final List<CheckoutRequest> requests = new ArrayList<>();
    private int counter;

    @Override
    public String name() {
        return "STRIPE";
    }

    @Override
    public synchronized CheckoutSession createCheckout(CheckoutRequest request) {
        requests.add(request);
        return byIdempotencyKey.computeIfAbsent(request.idempotencyKey(), key -> {
            String id = "cs_test_fake_" + (++counter) + "_" + System.nanoTime();
            return new CheckoutSession(id, "https://checkout.stripe.test/pay/" + id, request.expiresAt());
        });
    }

    public synchronized CheckoutRequest lastRequest() {
        return requests.get(requests.size() - 1);
    }

    public synchronized int requestCount() {
        return requests.size();
    }

    /** The session id at the end of a checkout URL this fake produced. */
    public static String sessionIdOf(String checkoutUrl) {
        return checkoutUrl.substring(checkoutUrl.lastIndexOf('/') + 1);
    }

    public static Instant soon() {
        return Instant.now().plusSeconds(3600);
    }
}
