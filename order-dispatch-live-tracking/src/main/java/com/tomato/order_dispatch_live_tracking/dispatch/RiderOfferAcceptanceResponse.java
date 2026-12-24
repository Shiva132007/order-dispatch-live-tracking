package com.tomato.order_dispatch_live_tracking.dispatch;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RiderOfferAcceptanceResponse(
    @JsonProperty("offer_id") UUID offerId,
    @JsonProperty("order_id") UUID orderId,
    String status
) {
}
