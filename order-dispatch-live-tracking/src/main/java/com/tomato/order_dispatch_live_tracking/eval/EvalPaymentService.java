package com.tomato.order_dispatch_live_tracking.eval;

import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderNotFoundException;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import com.tomato.order_dispatch_live_tracking.payment.PaymentProcessor;
import com.tomato.order_dispatch_live_tracking.payment.PaymentWebhookRequest;
import com.tomato.order_dispatch_live_tracking.payment.PaymentWebhookResponse;
import org.springframework.stereotype.Service;

@Service
public class EvalPaymentService {
    private final OrderRepository orderRepository;
    private final PaymentProcessor paymentProcessor;

    public EvalPaymentService(
        OrderRepository orderRepository,
        PaymentProcessor paymentProcessor
    ) {
        this.orderRepository = orderRepository;
        this.paymentProcessor = paymentProcessor;
    }

    public PaymentWebhookResponse simulateSuccess(UUID orderId) {
        Order order = orderRepository.findById(orderId)
            .orElseThrow(() -> new OrderNotFoundException(orderId));
        PaymentWebhookRequest event = new PaymentWebhookRequest(
            "eval-payment-" + orderId,
            "payment.succeeded",
            new PaymentWebhookRequest.Data(orderId, order.getTotal())
        );
        return paymentProcessor.process(event);
    }
}
