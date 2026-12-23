package com.tomato.order_dispatch_live_tracking.payment;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments")
public class PaymentWebhookController {
    private final PaymentWebhookService paymentWebhookService;

    public PaymentWebhookController(PaymentWebhookService paymentWebhookService) {
        this.paymentWebhookService = paymentWebhookService;
    }

    @PostMapping("/webhook")
    @Operation(summary = "Receive a signed payment-provider webhook")
    public ResponseEntity<PaymentWebhookResponse> receiveWebhook(
        @RequestHeader("X-Signature") String signature,
        @RequestBody String rawBody
    ) {
        return ResponseEntity.ok(paymentWebhookService.receive(signature, rawBody));
    }
}
