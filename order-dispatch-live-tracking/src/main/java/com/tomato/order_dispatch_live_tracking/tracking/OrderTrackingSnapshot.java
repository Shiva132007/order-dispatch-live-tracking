package com.tomato.order_dispatch_live_tracking.tracking;

import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.tomato.order_dispatch_live_tracking.order.Order;

public record OrderTrackingSnapshot(
    @JsonProperty("order_id") UUID orderId,
    Order.OrderStatus status,
    @JsonProperty("rider_location") RiderLocationSnapshot riderLocation,
    @JsonProperty("eta_minutes") Integer etaMinutes,
    @JsonProperty("updated_at") Instant updatedAt
) {
}
