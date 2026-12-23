package com.tomato.order_dispatch_live_tracking.order;

public class IdempotencyConflictException extends RuntimeException {
    public IdempotencyConflictException() {
        super("Idempotency-Key was already used with a different order request");
    }
}
