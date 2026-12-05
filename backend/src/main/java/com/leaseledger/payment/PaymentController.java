package com.leaseledger.payment;

import com.leaseledger.security.AuthenticatedUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    public record PaymentConfig(boolean onlinePaymentsEnabled) {
    }

    public record CheckoutResponse(String checkoutUrl) {
    }

    /** Lets the web app decide whether to show "Pay online". */
    @GetMapping("/api/payments/config")
    public PaymentConfig config() {
        return new PaymentConfig(paymentService.onlinePaymentsEnabled());
    }

    /** The tenant asks to pay an invoice; the answer is where to send their browser. */
    @PostMapping("/api/invoices/{invoiceId}/checkout")
    @PreAuthorize("hasRole('TENANT')")
    public CheckoutResponse checkout(@AuthenticationPrincipal AuthenticatedUser caller, @PathVariable Long invoiceId) {
        return new CheckoutResponse(paymentService.startCheckout(caller.id(), invoiceId));
    }

    /**
     * Stripe calls this, server to server. There's no login token: the Stripe-Signature
     * header is the proof of who sent it. The body is read as the exact raw string,
     * because the signature covers those exact bytes; parsing and re-serialising the JSON
     * first would change them and break verification.
     */
    @PostMapping("/api/payments/stripe/webhook")
    public ResponseEntity<Void> stripeWebhook(@RequestBody String payload,
                                              @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        paymentService.handleStripeWebhook(payload, signature);
        return ResponseEntity.ok().build();
    }
}
