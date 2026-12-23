package com.tomato.order_dispatch_live_tracking.order;

public class OrderStateConflictException extends RuntimeException {
    public OrderStateConflictException(String message) {
        super(message);
    }
}
