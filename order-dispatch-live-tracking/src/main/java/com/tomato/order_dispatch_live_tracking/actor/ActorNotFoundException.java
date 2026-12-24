package com.tomato.order_dispatch_live_tracking.actor;

public class ActorNotFoundException extends RuntimeException {
    public ActorNotFoundException(String actorType) {
        super(actorType + " actor was not found");
    }
}
