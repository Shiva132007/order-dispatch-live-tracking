package com.tomato.order_dispatch_live_tracking.support;

import java.util.List;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.order.Order;

public record SupportAskResponse(
    UUID orderId,
    Order.OrderStatus status,
    String answer,
    String delayReason,
    List<String> evidence,
    Integer etaMinutes
) {
}
