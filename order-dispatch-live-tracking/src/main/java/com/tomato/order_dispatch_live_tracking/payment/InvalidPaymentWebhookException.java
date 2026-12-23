package com.tomato.order_dispatch_live_tracking.payment;

public class InvalidPaymentWebhookException extends RuntimeException {
    public InvalidPaymentWebhookException(String message) {
        super(message);
    }
}
