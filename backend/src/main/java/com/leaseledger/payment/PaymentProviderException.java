package com.leaseledger.payment;

/** The payment provider is unreachable or refused the request. Shown to the user as 502. */
public class PaymentProviderException extends RuntimeException {

    public PaymentProviderException(String message, Throwable cause) {
        super(message, cause);
    }
}
