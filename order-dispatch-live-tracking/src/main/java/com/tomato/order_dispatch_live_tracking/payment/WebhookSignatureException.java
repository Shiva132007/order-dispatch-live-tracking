package com.tomato.order_dispatch_live_tracking.payment;

public class WebhookSignatureException extends RuntimeException {
    public WebhookSignatureException(String message) {
        super(message);
    }
}
