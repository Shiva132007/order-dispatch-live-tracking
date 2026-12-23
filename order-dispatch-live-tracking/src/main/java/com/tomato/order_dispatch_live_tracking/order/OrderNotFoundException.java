package com.tomato.order_dispatch_live_tracking.order;

import java.util.UUID;

public class OrderNotFoundException extends RuntimeException {
    public OrderNotFoundException(UUID orderId) {
        super("Order " + orderId + " was not found");
    }
}
