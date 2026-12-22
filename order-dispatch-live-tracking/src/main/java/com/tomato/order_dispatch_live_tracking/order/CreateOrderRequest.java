package com.tomato.order_dispatch_live_tracking.order;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

public record CreateOrderRequest(
    @NotNull UUID restaurantId,
    @NotNull @DecimalMin("0.01") BigDecimal total
){

}
