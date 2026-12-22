package com.tomato.order_dispatch_live_tracking.eval;

import java.math.BigDecimal;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record EvalActorsRequest(
    @Min(0) int riders,
    @Min(0) int restaurants,
    @Min(0) int customers,
    @NotNull @Valid Near near,
    @JsonProperty("rider_capacity") @Min(1) int riderCapacity
) {
    public record Near(
        @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") BigDecimal lat,
        @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") BigDecimal lng
    ) {
    }
}
