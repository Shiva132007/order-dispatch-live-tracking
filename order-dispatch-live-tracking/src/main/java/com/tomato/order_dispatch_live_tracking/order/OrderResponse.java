package com.tomato.order_dispatch_live_tracking.order;

import java.math.BigDecimal;
import java.util.UUID;

public record OrderResponse (
    UUID id,
    Order.OrderStatus status,
    BigDecimal total
){

}
