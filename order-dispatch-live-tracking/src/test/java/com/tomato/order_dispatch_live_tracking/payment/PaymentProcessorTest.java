package com.tomato.order_dispatch_live_tracking.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PaymentProcessorTest {

    @Test
    void validPaymentMarksOrderAcceptedAndStoresEvent() throws Exception {
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        PaymentEventRepository eventRepository =
            org.mockito.Mockito.mock(PaymentEventRepository.class);
        UUID orderId = UUID.randomUUID();
        Order order = order(orderId, "25.50");
        PaymentWebhookRequest event = event("evt_paid_1", orderId, "25.50");
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(eventRepository.findById(event.id())).thenReturn(Optional.empty());

        PaymentWebhookResponse response = new PaymentProcessor(
            orderRepository,
            eventRepository
        ).process(event);

        assertEquals(true, response.processed());
        assertEquals(false, response.duplicate());
        assertEquals(Order.OrderStatus.ACCEPTED, order.getStatus());
        assertEquals(PaymentStatus.SUCCEEDED, order.getPaymentStatus());
        verify(eventRepository).save(any(PaymentEvent.class));
    }

    @Test
    void rejectsPaymentAmountThatDoesNotMatchOrder() throws Exception {
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        PaymentEventRepository eventRepository =
            org.mockito.Mockito.mock(PaymentEventRepository.class);
        UUID orderId = UUID.randomUUID();
        Order order = order(orderId, "25.50");
        PaymentWebhookRequest event = event("evt_wrong_amount", orderId, "25.49");
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(eventRepository.findById(event.id())).thenReturn(Optional.empty());

        assertThrows(
            PaymentConflictException.class,
            () -> new PaymentProcessor(orderRepository, eventRepository).process(event)
        );
        assertEquals(Order.OrderStatus.PLACED, order.getStatus());
        assertEquals(PaymentStatus.PENDING, order.getPaymentStatus());
    }

    @Test
    void returnsSameResultForMatchingEventRetry() throws Exception {
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        PaymentEventRepository eventRepository =
            org.mockito.Mockito.mock(PaymentEventRepository.class);
        UUID orderId = UUID.randomUUID();
        PaymentWebhookRequest event = event("evt_retry", orderId, "25.50");
        Order order = order(orderId, "25.50");
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(eventRepository.findById(event.id())).thenReturn(Optional.of(
            new PaymentEvent(event.id(), event.type(), orderId, event.data().amount())
        ));

        PaymentWebhookResponse response = new PaymentProcessor(
            orderRepository,
            eventRepository
        ).process(event);

        assertEquals(true, response.processed());
        assertEquals(true, response.duplicate());
        assertEquals(Order.OrderStatus.PLACED, order.getStatus());
    }

    private Order order(UUID id, String total) throws Exception {
        var constructor = Order.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        Order order = constructor.newInstance();
        ReflectionTestUtils.setField(order, "id", id);
        ReflectionTestUtils.setField(order, "total", new BigDecimal(total));
        return order;
    }

    private PaymentWebhookRequest event(String eventId, UUID orderId, String amount) {
        return new PaymentWebhookRequest(
            eventId,
            "payment.succeeded",
            new PaymentWebhookRequest.Data(orderId, new BigDecimal(amount))
        );
    }
}
