package com.tomato.order_dispatch_live_tracking.dispatch;

public class DispatchAccessDeniedException extends RuntimeException {
    public DispatchAccessDeniedException() {
        super("A rider can only access their own dispatch offers");
    }
}
