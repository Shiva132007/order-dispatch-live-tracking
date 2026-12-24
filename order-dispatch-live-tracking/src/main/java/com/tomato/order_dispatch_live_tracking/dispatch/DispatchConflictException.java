package com.tomato.order_dispatch_live_tracking.dispatch;

public class DispatchConflictException extends RuntimeException {
    public DispatchConflictException(String message) {
        super(message);
    }
}
