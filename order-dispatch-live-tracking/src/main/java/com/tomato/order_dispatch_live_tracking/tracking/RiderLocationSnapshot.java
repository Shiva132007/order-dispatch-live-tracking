package com.tomato.order_dispatch_live_tracking.tracking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RiderLocationSnapshot(
    @JsonProperty("rider_id") UUID riderId,
    BigDecimal lat,
    BigDecimal lng,
    @JsonProperty("updated_at") Instant updatedAt,
    boolean online
) {
}
