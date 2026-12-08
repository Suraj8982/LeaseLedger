package com.leaseledger.payment;

import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.checkout.SessionCreateParams;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * Creates Stripe Checkout sessions: a payment page hosted by Stripe. The tenant types
 * their card number on Stripe's page, never on ours, so card data never reaches this
 * server or the web app.
 *
 * Only created when a Stripe key is configured; without one, online payments are off.
 */
@Component
@ConditionalOnExpression("'${leaseledger.payments.stripe-secret-key:}' != ''")
public class StripePaymentGateway implements PaymentGateway {

    private final StripeClient stripe;

    public StripePaymentGateway(PaymentProperties properties) {
        // A portfolio project must never be able to take real money. Live keys start
        // with sk_live_; refuse to start rather than risk it.
        if (!properties.stripeSecretKey().startsWith("sk_test_")) {
            throw new IllegalStateException("Only a Stripe test-mode key (sk_test_...) is allowed");
        }
        // A client object holding the key, rather than Stripe's global static setting,
        // so nothing else in the JVM can accidentally use or change it.
        this.stripe = new StripeClient(properties.stripeSecretKey());
    }

    @Override
    public String name() {
        return "STRIPE";
    }

    @Override
    public CheckoutSession createCheckout(CheckoutRequest request) {
        SessionCreateParams params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .addLineItem(SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency(request.currency())
                                .setUnitAmount(request.amountMinor())
                                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName(request.description())
                                        .build())
                                .build())
                        .build())
                .setCustomerEmail(request.customerEmail())
                // Our own reference, echoed back in the webhook, so the payment can be
                // matched to the invoice without trusting anything from the browser.
                .setClientReferenceId(String.valueOf(request.invoiceId()))
                .putMetadata("invoiceId", String.valueOf(request.invoiceId()))
                .setSuccessUrl(request.successUrl())
                .setCancelUrl(request.cancelUrl())
                .setExpiresAt(request.expiresAt().getEpochSecond())
                .build();

        // Idempotency key: if this call times out and is retried, Stripe returns the
        // session it already created instead of making a second one.
        RequestOptions options = RequestOptions.builder().setIdempotencyKey(request.idempotencyKey()).build();
        try {
            Session session = stripe.checkout().sessions().create(params, options);
            return new CheckoutSession(session.getId(), session.getUrl(), Instant.ofEpochSecond(session.getExpiresAt()));
        } catch (StripeException e) {
            throw new PaymentProviderException("Stripe could not create the checkout: " + e.getMessage(), e);
        }
    }

    @Override
    public CheckoutResult findCheckout(String sessionId) {
        try {
            Session session = stripe.checkout().sessions().retrieve(sessionId);
            CheckoutState state = switch (session.getStatus()) {
                case "open" -> CheckoutState.OPEN;
                case "complete" -> CheckoutState.COMPLETE;
                case "expired" -> CheckoutState.EXPIRED;
                default -> throw new IllegalStateException("Unknown checkout status " + session.getStatus());
            };
            return new CheckoutResult(state, "paid".equals(session.getPaymentStatus()),
                    session.getAmountTotal(), session.getCurrency(), session.getPaymentIntent());
        } catch (StripeException e) {
            throw new PaymentProviderException("Stripe could not look up the checkout: " + e.getMessage(), e);
        }
    }
}
