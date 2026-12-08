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
    private final Map<String, CheckoutResult> results = new HashMap<>();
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

    /** Open until a test says otherwise. */
    @Override
    public synchronized CheckoutResult findCheckout(String sessionId) {
        return results.getOrDefault(sessionId, new CheckoutResult(CheckoutState.OPEN, false, 0, "aed", null));
    }

    /** The tenant paid at the provider, whether or not a webhook has told the app. */
    public synchronized void paidAtProvider(String sessionId, long amountMinor) {
        results.put(sessionId, new CheckoutResult(CheckoutState.COMPLETE, true, amountMinor, "aed", "pi_test_" + sessionId));
    }

    public synchronized void expiredAtProvider(String sessionId) {
        results.put(sessionId, new CheckoutResult(CheckoutState.EXPIRED, false, 0, "aed", null));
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
