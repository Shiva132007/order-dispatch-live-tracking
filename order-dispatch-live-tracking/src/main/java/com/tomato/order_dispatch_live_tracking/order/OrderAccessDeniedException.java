package com.tomato.order_dispatch_live_tracking.order;

public class OrderAccessDeniedException extends RuntimeException {
    public OrderAccessDeniedException() {
        super("Actor is not allowed to perform this order action");
    }
}
