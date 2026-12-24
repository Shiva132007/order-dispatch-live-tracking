package com.tomato.order_dispatch_live_tracking.api;

public record ApiErrorResponse(
    String timestamp,
    int status,
    String error,
    String message,
    String path
) {
}
