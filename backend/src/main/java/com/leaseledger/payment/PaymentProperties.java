package com.leaseledger.payment;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under "leaseledger.payments".
 *
 * @param stripeSecretKey     Stripe's test-mode secret key (sk_test_...). Blank turns online payments off.
 * @param stripeWebhookSecret signing secret of the Stripe webhook endpoint (whsec_...)
 * @param webAppUrl           where Stripe sends the tenant back after paying or cancelling
 */
@ConfigurationProperties("leaseledger.payments")
public record PaymentProperties(String stripeSecretKey, String stripeWebhookSecret, String webAppUrl) {

    public boolean stripeConfigured() {
        return stripeSecretKey != null && !stripeSecretKey.isBlank();
    }
}
