package com.tomato.order_dispatch_live_tracking.payment;

public class PaymentConflictException extends RuntimeException {
    public PaymentConflictException(String message) {
        super(message);
    }
}
