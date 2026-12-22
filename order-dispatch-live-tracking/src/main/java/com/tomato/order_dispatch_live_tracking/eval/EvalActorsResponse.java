package com.tomato.order_dispatch_live_tracking.eval;

import java.util.List;
import java.util.UUID;

public record EvalActorsResponse(
    List<Rider> riders,
    List<Actor> restaurants,
    List<Actor> customers
) {
    public record Rider(UUID id, String token, int capacity) {
    }

    public record Actor(UUID id, String token) {
    }
}
