package com.tomato.order_dispatch_live_tracking.payment;

import java.math.BigDecimal;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record PaymentWebhookRequest(
    String id,
    String type,
    Data data
) {
    public record Data(
        @JsonProperty("order_id") UUID orderId,
        BigDecimal amount
    ) {
    }
}
