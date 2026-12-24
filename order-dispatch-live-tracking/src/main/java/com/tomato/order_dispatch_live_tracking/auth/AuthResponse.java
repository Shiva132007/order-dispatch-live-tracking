package com.tomato.order_dispatch_live_tracking.auth;

import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.ActorRole;

public record AuthResponse(
    UUID id,
    String displayName,
    String email,
    ActorRole role,
    String token
) {
}
