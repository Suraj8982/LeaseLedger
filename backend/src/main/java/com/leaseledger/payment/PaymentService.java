package com.leaseledger.payment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.leaseledger.common.ConflictException;
import com.leaseledger.common.NotFoundException;
import com.leaseledger.lease.Invoice;
import com.leaseledger.lease.InvoiceRepository;
import com.leaseledger.lease.InvoiceStatus;
import com.leaseledger.lease.InvoiceType;
import com.leaseledger.notification.Notification;
import com.leaseledger.notification.NotificationOutbox;
import com.leaseledger.notification.NotificationType;
import com.leaseledger.payment.PaymentGateway.CheckoutRequest;
import com.leaseledger.payment.PaymentGateway.CheckoutResult;
import com.leaseledger.payment.PaymentGateway.CheckoutSession;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Online payment of an invoice, in two halves:
 *
 * <ol>
 *   <li>{@link #startCheckout}: the tenant asks to pay; we ask the provider for a payment
 *       page and send the tenant there. If an earlier page is still unresolved, we first
 *       ask the provider what became of it, in case its confirmation never reached us.</li>
 *   <li>{@link #handleStripeWebhook}: the provider calls us, server to server, signed, to
 *       say the money was collected, and the invoice is marked paid.</li>
 * </ol>
 *
 * The tenant's browser coming back to a "success" page proves nothing: anyone can type
 * that address. Only the provider's own word counts: a signed webhook, or its answer when
 * we ask it directly.
 */
@Service
public class PaymentService {

    static final String CURRENCY = "aed";
    /** Stripe requires at least 30 minutes; an hour gives the tenant time to find their card. */
    static final Duration CHECKOUT_LIFETIME = Duration.ofHours(1);

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final ObjectProvider<PaymentGateway> gateway;
    private final StripeWebhookVerifier webhookVerifier;
    private final PaymentRepository payments;
    private final ProcessedWebhookEventRepository processedEvents;
    private final InvoiceRepository invoices;
    private final NotificationOutbox outbox;
    private final PaymentProperties properties;
    private final ObjectMapper json;
    private final Clock clock;

    public PaymentService(ObjectProvider<PaymentGateway> gateway, StripeWebhookVerifier webhookVerifier,
                          PaymentRepository payments, ProcessedWebhookEventRepository processedEvents,
                          InvoiceRepository invoices, NotificationOutbox outbox, PaymentProperties properties,
                          ObjectMapper json, Clock clock) {
        this.gateway = gateway;
        this.webhookVerifier = webhookVerifier;
        this.payments = payments;
        this.processedEvents = processedEvents;
        this.invoices = invoices;
        this.outbox = outbox;
        this.properties = properties;
        this.json = json;
        this.clock = clock;
    }

    public boolean onlinePaymentsEnabled() {
        return gateway.getIfAvailable() != null;
    }

    // ---- 1. Starting a payment ------------------------------------------------------------

    /**
     * @return where to send the tenant: the provider's payment page for this invoice, or
     *         the app's own result page if it turns out they have already paid
     */
    @Transactional
    public String startCheckout(Long tenantId, Long invoiceId) {
        PaymentGateway provider = gateway.getIfAvailable();
        if (provider == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Online payments are not set up");
        }
        // Lookup and ownership check in one query: only this tenant's own invoices.
        Invoice invoice = invoices.findByIdAndLeaseTenantId(invoiceId, tenantId)
                .orElseThrow(() -> new NotFoundException("Invoice not found"));
        if (invoice.getStatus() != InvoiceStatus.PENDING) {
            throw new ConflictException("This invoice is " + invoice.getStatus().name().toLowerCase(Locale.ROOT)
                    + " and cannot be paid");
        }

        Instant now = Instant.now(clock);
        String base = properties.webAppUrl() + "/payments/result?invoice=" + invoiceId;

        // Our record of an earlier checkout can be out of date: if its webhook never
        // arrived, a paid one still looks pending here. Ask the provider before reusing or
        // replacing it, or the tenant could be sent to a dead page or charged twice. If the
        // provider can't be asked, this fails (502) and no new checkout is created.
        String openCheckout = null;
        for (Payment existing : payments.findByInvoiceIdOrderByIdDesc(invoiceId)) {
            if (existing.getStatus() != PaymentStatus.PENDING) {
                continue;
            }
            CheckoutResult result = provider.findCheckout(existing.getProviderSessionId());
            switch (result.state()) {
                case COMPLETE -> {
                    settle(existing, result);
                    return base + "&outcome=success";
                }
                case EXPIRED -> existing.expire(now);
                case OPEN -> {
                    if (openCheckout == null && existing.isReusable(now)) {
                        openCheckout = existing.getCheckoutUrl();
                    }
                }
            }
        }
        // A tenant who clicks "Pay" twice, or comes back to it, goes to the same payment
        // page rather than a second one: two open checkouts could both be paid.
        if (openCheckout != null) {
            return openCheckout;
        }

        long attempt = payments.countByInvoiceId(invoiceId) + 1;
        CheckoutSession session = provider.createCheckout(new CheckoutRequest(
                invoiceId,
                toMinorUnits(invoice.getAmount()),
                CURRENCY,
                describe(invoice),
                invoice.getLease().getTenant().getEmail(),
                base + "&outcome=success",
                base + "&outcome=cancelled",
                now.plus(CHECKOUT_LIFETIME),
                // Same invoice and attempt number = same key, so a retried or doubled
                // request gets the same checkout back from the provider.
                "invoice-" + invoiceId + "-attempt-" + attempt));
        try {
            payments.saveAndFlush(new Payment(invoice, provider.name(), session.id(), session.url(),
                    invoice.getAmount(), CURRENCY, session.expiresAt(), now));
        } catch (DataIntegrityViolationException e) {
            // A simultaneous request already saved this same session (same idempotency key).
            log.info("Checkout session {} was already recorded by a concurrent request", session.id());
        }
        return session.url();
    }

    // ---- 2. The provider's confirmation ---------------------------------------------------

    /**
     * Handles one signed webhook delivery from Stripe. Safe to receive the same event any
     * number of times: providers deliver at least once and retry until they get a 2xx.
     */
    @Transactional
    public void handleStripeWebhook(String payload, String signatureHeader) {
        // 1. Authenticate: reject anything Stripe didn't sign (400, and nothing changes).
        webhookVerifier.verify(payload, signatureHeader);

        JsonNode event = parse(payload);
        String eventId = event.path("id").asText();
        String type = event.path("type").asText();

        // 2. Deduplicate: claim the event id first. If it's already there, this is a repeat
        //    delivery and has been handled. If two deliveries race, the second one's insert
        //    hits the primary key and fails, Stripe retries it later, and it then finds the row.
        if (processedEvents.existsById(eventId)) {
            log.info("Webhook event {} ({}) already processed; ignoring the repeat", eventId, type);
            return;
        }
        processedEvents.saveAndFlush(new ProcessedWebhookEvent(eventId, type, Instant.now(clock)));

        // 3. Act on the events we care about. Anything else is acknowledged and ignored.
        JsonNode session = event.path("data").path("object");
        switch (type) {
            case "checkout.session.completed" -> sessionCompleted(session);
            case "checkout.session.expired" -> sessionExpired(session);
            default -> log.debug("Ignoring webhook event type {}", type);
        }
    }

    private void sessionCompleted(JsonNode session) {
        Payment payment = findPayment(session);
        if (payment != null) {
            settle(payment, new CheckoutResult(PaymentGateway.CheckoutState.COMPLETE,
                    "paid".equals(session.path("payment_status").asText()),
                    session.path("amount_total").asLong(-1),
                    session.path("currency").asText(),
                    session.path("payment_intent").asText(null)));
        }
    }

    /** Applies a finished checkout, whether we heard of it by webhook or by asking. */
    private void settle(Payment payment, CheckoutResult result) {
        // Already applied: the webhook arrived after we had asked the provider ourselves.
        // Without this, the now-paid invoice would look like it had been paid twice.
        if (payment.getStatus() == PaymentStatus.SUCCEEDED || payment.getStatus() == PaymentStatus.REFUND_REQUIRED) {
            return;
        }
        // "complete" can also mean "started a bank transfer that may still fail". Cards
        // are paid immediately; anything else waits for a later event.
        if (!result.paid()) {
            log.info("Checkout {} completed but not yet paid", payment.getProviderSessionId());
            return;
        }
        Instant now = Instant.now(clock);
        String providerPaymentId = result.paymentId();

        // Never assume the provider charged what we asked: check amount and currency.
        long charged = result.amountMinor();
        String currency = result.currency();
        if (charged != toMinorUnits(payment.getAmount()) || !CURRENCY.equalsIgnoreCase(currency)) {
            payment.fail(PaymentStatus.FAILED, providerPaymentId,
                    "Charged " + charged + " " + currency + ", expected " + toMinorUnits(payment.getAmount()) + " " + CURRENCY, now);
            log.error("Payment {} amount mismatch: charged {} {}, invoice expects {} {}",
                    payment.getId(), charged, currency, toMinorUnits(payment.getAmount()), CURRENCY);
            return;
        }

        Invoice invoice = payment.getInvoice();
        if (invoice.getStatus() != InvoiceStatus.PENDING) {
            // Paid twice (another checkout, or a cheque recorded meanwhile), or the lease
            // ended. The money was taken, so flag it for a refund instead of losing track.
            payment.fail(PaymentStatus.REFUND_REQUIRED, providerPaymentId,
                    "Invoice was already " + invoice.getStatus().name().toLowerCase(Locale.ROOT), now);
            log.warn("Payment {} collected for invoice {} that is {}: refund required",
                    payment.getId(), invoice.getId(), invoice.getStatus());
            return;
        }

        // The invoice, the payment and the receipt email are saved in this one transaction.
        invoice.markPaid(now, "Card, Stripe " + providerPaymentId);
        payment.succeed(providerPaymentId, now);
        outbox.add(receipt(invoice, providerPaymentId));
        log.info("Invoice {} paid online by payment {}", invoice.getId(), payment.getId());
    }

    private void sessionExpired(JsonNode session) {
        Payment payment = findPayment(session);
        if (payment != null && payment.getStatus() == PaymentStatus.PENDING) {
            payment.expire(Instant.now(clock));
        }
    }

    private Payment findPayment(JsonNode session) {
        String sessionId = session.path("id").asText();
        Payment payment = payments.findByProviderSessionId(sessionId).orElse(null);
        if (payment == null) {
            // A checkout this app didn't create (for example from Stripe's dashboard).
            log.warn("Webhook for unknown checkout session {}; ignoring", sessionId);
        }
        return payment;
    }

    // ---- helpers ---------------------------------------------------------------------------

    /** AED 25,500.00 becomes 2550000 fils. Exact: fails rather than round a fractional fil. */
    static long toMinorUnits(BigDecimal amount) {
        return amount.movePointRight(2).longValueExact();
    }

    private static String describe(Invoice invoice) {
        String what = invoice.getType() == InvoiceType.DEPOSIT
                ? "Security deposit"
                : "Rent payment " + invoice.getSequenceNo() + " of " + invoice.getLease().getInstallments();
        return what + " · Unit " + invoice.getLease().getUnit().getUnitNumber() + ", "
                + invoice.getLease().getUnit().getProperty().getName();
    }

    private Notification receipt(Invoice invoice, String providerPaymentId) {
        var tenant = invoice.getLease().getTenant();
        String amount = String.format(Locale.ENGLISH, "AED %,.2f", invoice.getAmount());
        return new Notification(
                "invoice-" + invoice.getId() + "-paid-online",
                NotificationType.PAYMENT_RECEIVED,
                tenant.getEmail(),
                tenant.getFullName(),
                "Payment received: " + amount,
                "Hi " + tenant.getFullName() + ",\n\n"
                        + "We received your card payment of " + amount + " for " + describe(invoice) + ".\n\n"
                        + "Payment reference: " + providerPaymentId + "\n\n"
                        + "LeaseLedger");
    }

    private JsonNode parse(String payload) {
        try {
            return json.readTree(payload);
        } catch (JsonProcessingException e) {
            throw new StripeWebhookVerifier.InvalidWebhookException("Webhook body is not valid JSON");
        }
    }
}
