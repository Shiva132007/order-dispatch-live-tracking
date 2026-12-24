package com.tomato.order_dispatch_live_tracking.eval;

import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.payment.PaymentWebhookResponse;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/eval/payments")
@ConditionalOnProperty(
    name = "app.eval.actors.enabled",
    havingValue = "true"
)
public class EvalPaymentController {
    private final EvalPaymentService evalPaymentService;
    private final EvalAccessKeyService evalAccessKeyService;

    public EvalPaymentController(
        EvalPaymentService evalPaymentService,
        EvalAccessKeyService evalAccessKeyService
    ) {
        this.evalPaymentService = evalPaymentService;
        this.evalAccessKeyService = evalAccessKeyService;
    }

    @PostMapping("/{orderId}/succeed")
    @Operation(summary = "Simulate a successful payment for local evaluation only")
    public PaymentWebhookResponse simulateSuccess(
        @PathVariable UUID orderId,
        @RequestHeader(value = "X-Demo-Access-Key", required = false)
            String accessKey
    ) {
        evalAccessKeyService.verify(accessKey);
        return evalPaymentService.simulateSuccess(orderId);
    }
}
