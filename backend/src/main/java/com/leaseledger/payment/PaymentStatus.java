package com.leaseledger.payment;

public enum PaymentStatus {
    /** Checkout created; the tenant may be on the payment page right now. */
    PENDING,
    /** The provider confirmed the money was collected, and the invoice is now paid. */
    SUCCEEDED,
    /** The checkout timed out without payment. */
    EXPIRED,
    /** The provider's confirmation didn't match what we asked for (amount or currency). */
    FAILED,
    /**
     * Money was collected but the invoice was already paid some other way (two checkouts,
     * or a cheque recorded meanwhile). Someone has to refund it.
     */
    REFUND_REQUIRED
}
