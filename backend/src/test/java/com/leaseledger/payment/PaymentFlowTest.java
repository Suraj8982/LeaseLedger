package com.leaseledger.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.leaseledger.notification.NotificationConsumer;
import com.leaseledger.notification.OutboxPublisher;
import com.leaseledger.support.ApiTestBase;
import com.leaseledger.support.FakeEmailSender;
import com.leaseledger.support.FakePaymentGateway;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

class PaymentFlowTest extends ApiTestBase {

    @Autowired
    FakePaymentGateway gateway;

    @Autowired
    PaymentRepository payments;

    @Autowired
    OutboxPublisher publisher;

    @Autowired
    NotificationConsumer consumer;

    @Autowired
    FakeEmailSender email;

    /** A manager, a tenant, and one invoice of AED 5,000 due today. */
    private record Setup(Account manager, Account tenant, long leaseId, long invoiceId) {
    }

    private Setup setup() throws Exception {
        Account manager = register("MANAGER");
        Account tenant = register("TENANT");
        JsonNode lease = bodyOf(send(post("/api/leases"), manager, Map.of(
                "unitId", createUnit(manager, "5000.00"), "tenantEmail", tenant.email(),
                "startDate", LocalDate.now().toString(), "termMonths", 1, "installments", 1))
                .andExpect(status().isCreated()));
        return new Setup(manager, tenant, lease.get("lease").get("id").asLong(),
                lease.get("invoices").get(0).get("id").asLong());
    }

    private String startCheckout(Setup s) throws Exception {
        return bodyOf(send(post("/api/invoices/" + s.invoiceId() + "/checkout"), s.tenant(), null)
                .andExpect(status().isOk())).get("checkoutUrl").asText();
    }

    // ---- webhook helpers: build and sign an event exactly as Stripe does ------------------

    private static String completedEvent(String eventId, String sessionId, long amountTotal, String currency) {
        return """
                {"id":"%s","object":"event","type":"checkout.session.completed",
                 "data":{"object":{"id":"%s","object":"checkout.session","payment_status":"paid",
                   "amount_total":%d,"currency":"%s","payment_intent":"pi_test_%s"}}}
                """.formatted(eventId, sessionId, amountTotal, currency, sessionId);
    }

    /** Stripe-Signature: t=<unix time>,v1=<hex HMAC-SHA256 of "<t>.<body>" with the endpoint secret> */
    static String sign(String payload, String secret, long timestamp) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(digest);
    }

    private ResultActions deliver(String payload, String signatureHeader) throws Exception {
        var request = post("/api/payments/stripe/webhook").contentType(MediaType.APPLICATION_JSON).content(payload);
        if (signatureHeader != null) {
            request.header("Stripe-Signature", signatureHeader);
        }
        return mvc.perform(request);
    }

    private ResultActions deliverSigned(String payload) throws Exception {
        return deliver(payload, sign(payload, WEBHOOK_SECRET, System.currentTimeMillis() / 1000));
    }

    private static String newEventId() {
        return "evt_test_" + UUID.randomUUID();
    }

    // ---- tests ---------------------------------------------------------------------------

    @Test
    void paymentsAreReportedAsEnabled() throws Exception {
        send(get("/api/payments/config"), register("TENANT"), null)
                .andExpect(jsonPath("$.onlinePaymentsEnabled").value(true));
    }

    @Test
    void tenantPaysOnlineAndTheSignedWebhookMarksTheInvoicePaid() throws Exception {
        Setup s = setup();

        String checkoutUrl = startCheckout(s);
        var request = gateway.lastRequest();
        assertThat(request.amountMinor()).isEqualTo(500_000); // AED 5,000.00 in fils
        assertThat(request.currency()).isEqualTo("aed");
        assertThat(request.customerEmail()).isEqualTo(s.tenant().email());
        assertThat(request.successUrl()).contains("/payments/result?invoice=" + s.invoiceId());
        // Coming back from the payment page proves nothing: still unpaid.
        send(get("/api/invoices/" + s.invoiceId()), s.tenant(), null).andExpect(jsonPath("$.status").value("PENDING"));

        deliverSigned(completedEvent(newEventId(), FakePaymentGateway.sessionIdOf(checkoutUrl), 500_000, "aed"))
                .andExpect(status().isOk());

        send(get("/api/invoices/" + s.invoiceId()), s.tenant(), null)
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paymentReference").value(org.hamcrest.Matchers.startsWith("Card, Stripe pi_test_")));

        // A receipt goes out through the usual outbox, queue and worker.
        publisher.publishPending();
        consumer.poll();
        assertThat(email.sentTo(s.tenant().email()))
                .anyMatch(e -> e.subject().equals("Payment received: AED 5,000.00"));
    }

    @Test
    void theSameEventDeliveredTwiceIsProcessedOnce() throws Exception {
        Setup s = setup();
        String sessionId = FakePaymentGateway.sessionIdOf(startCheckout(s));
        String event = completedEvent(newEventId(), sessionId, 500_000, "aed");

        deliverSigned(event).andExpect(status().isOk());
        deliverSigned(event).andExpect(status().isOk()); // a retry: acknowledged, nothing changes

        Payment payment = payments.findByProviderSessionId(sessionId).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
    }

    @Test
    void webhooksWithoutAValidSignatureAreRejectedAndChangeNothing() throws Exception {
        Setup s = setup();
        String event = completedEvent(newEventId(), FakePaymentGateway.sessionIdOf(startCheckout(s)), 500_000, "aed");
        long now = System.currentTimeMillis() / 1000;

        deliver(event, null).andExpect(status().isBadRequest());
        deliver(event, sign(event, "whsec_someone_elses_secret", now)).andExpect(status().isBadRequest());
        // Signed correctly, then the body was altered: the signature no longer matches.
        deliver(event.replace("500000", "1"), sign(event, WEBHOOK_SECRET, now)).andExpect(status().isBadRequest());
        // A genuine but old delivery being replayed: outside the 5-minute tolerance.
        deliver(event, sign(event, WEBHOOK_SECRET, now - 3600)).andExpect(status().isBadRequest());

        send(get("/api/invoices/" + s.invoiceId()), s.tenant(), null).andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void aChargeForTheWrongAmountDoesNotPayTheInvoice() throws Exception {
        Setup s = setup();
        String sessionId = FakePaymentGateway.sessionIdOf(startCheckout(s));

        deliverSigned(completedEvent(newEventId(), sessionId, 100, "aed")).andExpect(status().isOk());

        send(get("/api/invoices/" + s.invoiceId()), s.tenant(), null).andExpect(jsonPath("$.status").value("PENDING"));
        assertThat(payments.findByProviderSessionId(sessionId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    void payingAnInvoiceThatWasAlreadyPaidIsFlaggedForRefund() throws Exception {
        Setup s = setup();
        String sessionId = FakePaymentGateway.sessionIdOf(startCheckout(s));
        // Meanwhile the manager records a cheque for the same invoice.
        send(post("/api/invoices/" + s.invoiceId() + "/mark-paid"), s.manager(), Map.of("reference", "Cheque 42"))
                .andExpect(status().isOk());

        deliverSigned(completedEvent(newEventId(), sessionId, 500_000, "aed")).andExpect(status().isOk());

        Payment payment = payments.findByProviderSessionId(sessionId).orElseThrow();
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUND_REQUIRED);
        send(get("/api/invoices/" + s.invoiceId()), s.tenant(), null)
                .andExpect(jsonPath("$.paymentReference").value("Cheque 42"));
    }

    @Test
    void clickingPayTwiceReusesTheOpenCheckout_andAnExpiredOneIsReplaced() throws Exception {
        Setup s = setup();
        String first = startCheckout(s);
        int requestsAfterFirst = gateway.requestCount();

        assertThat(startCheckout(s)).isEqualTo(first);
        assertThat(gateway.requestCount()).isEqualTo(requestsAfterFirst); // the provider wasn't asked again

        String expired = """
                {"id":"%s","type":"checkout.session.expired","data":{"object":{"id":"%s"}}}
                """.formatted(newEventId(), FakePaymentGateway.sessionIdOf(first));
        deliverSigned(expired).andExpect(status().isOk());

        assertThat(startCheckout(s)).isNotEqualTo(first);
    }

    @Test
    void whenTheWebhookNeverArrivedPayingAgainFindsTheEarlierPaymentInsteadOfChargingTwice() throws Exception {
        Setup s = setup();
        String sessionId = FakePaymentGateway.sessionIdOf(startCheckout(s));
        gateway.paidAtProvider(sessionId, 500_000);
        int requestsBefore = gateway.requestCount();

        // Not the finished checkout, and not a new one: the app's own result page.
        assertThat(startCheckout(s)).endsWith("/payments/result?invoice=" + s.invoiceId() + "&outcome=success");
        assertThat(gateway.requestCount()).isEqualTo(requestsBefore);
        send(get("/api/invoices/" + s.invoiceId()), s.tenant(), null).andExpect(jsonPath("$.status").value("PAID"));

        // The webhook turns up late. It's the same payment, not a second one to refund.
        deliverSigned(completedEvent(newEventId(), sessionId, 500_000, "aed")).andExpect(status().isOk());
        assertThat(payments.findByProviderSessionId(sessionId).orElseThrow().getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
    }

    @Test
    void whenTheExpiryWebhookNeverArrivedPayingAgainStartsANewCheckout() throws Exception {
        Setup s = setup();
        String first = startCheckout(s);
        gateway.expiredAtProvider(FakePaymentGateway.sessionIdOf(first));

        assertThat(startCheckout(s)).isNotEqualTo(first).startsWith("https://checkout.stripe.test/");
        assertThat(payments.findByProviderSessionId(FakePaymentGateway.sessionIdOf(first)).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.EXPIRED);
    }

    @Test
    void onlyTheInvoicesTenantCanPayAndOnlyWhilePending() throws Exception {
        Setup s = setup();
        String url = "/api/invoices/" + s.invoiceId() + "/checkout";

        send(post(url), s.manager(), null).andExpect(status().isForbidden());
        send(post(url), register("TENANT"), null).andExpect(status().isNotFound());
        send(get("/api/invoices/" + s.invoiceId()), register("TENANT"), null).andExpect(status().isNotFound());

        send(post("/api/invoices/" + s.invoiceId() + "/mark-paid"), s.manager(), null).andExpect(status().isOk());
        send(post(url), s.tenant(), null).andExpect(status().isConflict());
    }

    @Test
    void eventsForCheckoutsThisAppDidNotCreateAreAcknowledgedAndIgnored() throws Exception {
        deliverSigned(completedEvent(newEventId(), "cs_test_unknown", 500_000, "aed")).andExpect(status().isOk());
        deliverSigned("""
                {"id":"%s","type":"customer.created","data":{"object":{"id":"cus_123"}}}
                """.formatted(newEventId())).andExpect(status().isOk());
    }
}
