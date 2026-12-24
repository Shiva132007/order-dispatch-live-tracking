package com.tomato.order_dispatch_live_tracking.dispatch;

import java.util.UUID;

public class DispatchOfferNotFoundException extends RuntimeException {
    public DispatchOfferNotFoundException(UUID offerId) {
        super("Dispatch offer not found: " + offerId);
    }
}
