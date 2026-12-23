package com.tomato.order_dispatch_live_tracking.payment;

public record PaymentWebhookResponse(
    boolean processed,
    boolean duplicate
) {
}
