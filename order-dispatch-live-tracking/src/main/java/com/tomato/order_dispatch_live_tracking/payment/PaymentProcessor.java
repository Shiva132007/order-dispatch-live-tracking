package com.tomato.order_dispatch_live_tracking.payment;

import java.util.Optional;

import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderNotFoundException;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentProcessor {
    private final OrderRepository orderRepository;
    private final PaymentEventRepository paymentEventRepository;

    public PaymentProcessor(
        OrderRepository orderRepository,
        PaymentEventRepository paymentEventRepository
    ) {
        this.orderRepository = orderRepository;
        this.paymentEventRepository = paymentEventRepository;
    }

    @Transactional
    public PaymentWebhookResponse process(PaymentWebhookRequest event) {
        Order order = orderRepository.findByIdForUpdate(event.data().orderId())
            .orElseThrow(() -> new OrderNotFoundException(event.data().orderId()));

        Optional<PaymentEvent> existingEvent =
            paymentEventRepository.findById(event.id());
        if (existingEvent.isPresent()) {
            PaymentEvent saved = existingEvent.get();
            if (!saved.getOrderId().equals(event.data().orderId())
                || !saved.getType().equals(event.type())
                || saved.getAmount().compareTo(event.data().amount()) != 0) {
                throw new PaymentConflictException(
                    "Payment event ID was already used with different data"
                );
            }
            return new PaymentWebhookResponse(true, true);
        }

        if (order.getTotal().compareTo(event.data().amount()) != 0) {
            throw new PaymentConflictException(
                "Payment amount does not match the order total"
            );
        }
        if (order.getPaymentStatus() == PaymentStatus.SUCCEEDED) {
            throw new PaymentConflictException(
                "Order already has a successful payment"
            );
        }
        try {
            order.markPaymentSucceeded();
        } catch (IllegalStateException exception) {
            throw new PaymentConflictException(exception.getMessage());
        }

        paymentEventRepository.save(new PaymentEvent(
            event.id(),
            event.type(),
            event.data().orderId(),
            event.data().amount()
        ));
        return new PaymentWebhookResponse(true, false);
    }
}
