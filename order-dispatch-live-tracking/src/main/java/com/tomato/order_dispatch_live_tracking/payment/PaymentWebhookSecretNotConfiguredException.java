package com.tomato.order_dispatch_live_tracking.payment;

public class PaymentWebhookSecretNotConfiguredException extends RuntimeException {
    public PaymentWebhookSecretNotConfiguredException() {
        super("Payment webhook secret is not configured");
    }
}
