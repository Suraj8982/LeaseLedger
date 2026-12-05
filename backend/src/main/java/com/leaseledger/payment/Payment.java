package com.leaseledger.payment;

import com.leaseledger.lease.Invoice;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

/** One attempt to pay one invoice through the payment provider. */
@Entity
@Table(name = "payments")
public class Payment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private Invoice invoice;

    @Column(nullable = false, updatable = false)
    private String provider;

    @Column(name = "provider_session_id", nullable = false, updatable = false)
    private String providerSessionId;

    @Column(name = "provider_payment_id")
    private String providerPaymentId;

    @Column(name = "checkout_url", nullable = false, updatable = false)
    private String checkoutUrl;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(nullable = false, updatable = false)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // Two webhook deliveries racing to update the same payment: the second one's UPDATE
    // finds a newer version and fails instead of overwriting (optimistic locking).
    @Version
    @Column(nullable = false)
    private Long version;

    protected Payment() {
    }

    public Payment(Invoice invoice, String provider, String providerSessionId, String checkoutUrl,
                   BigDecimal amount, String currency, Instant expiresAt, Instant now) {
        this.invoice = invoice;
        this.provider = provider;
        this.providerSessionId = providerSessionId;
        this.checkoutUrl = checkoutUrl;
        this.amount = amount;
        this.currency = currency;
        this.status = PaymentStatus.PENDING;
        this.expiresAt = expiresAt;
        this.createdAt = now;
        this.updatedAt = now;
    }

    void succeed(String providerPaymentId, Instant now) {
        this.status = PaymentStatus.SUCCEEDED;
        this.providerPaymentId = providerPaymentId;
        this.updatedAt = now;
    }

    void fail(PaymentStatus status, String providerPaymentId, String reason, Instant now) {
        this.status = status;
        this.providerPaymentId = providerPaymentId;
        this.failureReason = reason;
        this.updatedAt = now;
    }

    void expire(Instant now) {
        this.status = PaymentStatus.EXPIRED;
        this.updatedAt = now;
    }

    /** Still worth sending the tenant back to: pending, and not about to time out. */
    boolean isReusable(Instant now) {
        return status == PaymentStatus.PENDING && expiresAt.isAfter(now.plusSeconds(120));
    }

    public Long getId() {
        return id;
    }

    public Invoice getInvoice() {
        return invoice;
    }

    public String getProviderSessionId() {
        return providerSessionId;
    }

    public String getProviderPaymentId() {
        return providerPaymentId;
    }

    public String getCheckoutUrl() {
        return checkoutUrl;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }
}
