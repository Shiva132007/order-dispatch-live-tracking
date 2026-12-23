package com.tomato.order_dispatch_live_tracking.order;

import jakarta.validation.constraints.NotNull;

public record OrderStatusRequest(
    @NotNull Order.OrderStatus status
) {
}
