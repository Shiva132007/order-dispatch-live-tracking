package com.tomato.order_dispatch_live_tracking.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchJobRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class OrderStateMachineTest {

    @Test
    void requiresPaymentBeforeAcceptanceAndAllowsOnlyForwardProgress() {
        Order order = new Order();

        assertThrows(
            IllegalStateException.class,
            () -> order.transitionTo(Order.OrderStatus.ACCEPTED)
        );
        assertThrows(
            IllegalStateException.class,
            () -> order.transitionTo(Order.OrderStatus.READY)
        );

        order.markPaymentSucceeded();
        order.transitionTo(Order.OrderStatus.READY);
        order.assignRider(UUID.randomUUID());
        order.transitionTo(Order.OrderStatus.PICKED_UP);
        order.transitionTo(Order.OrderStatus.DELIVERED);

        assertEquals(Order.OrderStatus.DELIVERED, order.getStatus());
    }

    @Test
    void onlyOwningRestaurantCanMoveAcceptedOrderToReady() {
        OrderRepository repository = org.mockito.Mockito.mock(OrderRepository.class);
        com.tomato.order_dispatch_live_tracking.actor.ActorRepository actorRepository =
            org.mockito.Mockito.mock(
                com.tomato.order_dispatch_live_tracking.actor.ActorRepository.class
            );
        DispatchJobRepository dispatchJobRepository =
            org.mockito.Mockito.mock(DispatchJobRepository.class);
        OrderService service = new OrderService(
            repository,
            actorRepository,
            dispatchJobRepository
        );
        UUID orderId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();
        Order order = new Order();
        ReflectionTestUtils.setField(order, "id", orderId);
        ReflectionTestUtils.setField(order, "restaurantId", restaurantId);
        order.markPaymentSucceeded();
        org.mockito.Mockito.when(repository.findByIdForUpdate(orderId))
            .thenReturn(java.util.Optional.of(order));

        assertThrows(
            OrderAccessDeniedException.class,
            () -> service.transitionStatus(
                orderId,
                UUID.randomUUID(),
                ActorRole.RESTAURANT,
                Order.OrderStatus.READY
            )
        );

        OrderResponse response = service.transitionStatus(
            orderId,
            restaurantId,
            ActorRole.RESTAURANT,
            Order.OrderStatus.READY
        );
        assertEquals(Order.OrderStatus.READY, response.status());
        org.mockito.Mockito.verify(dispatchJobRepository).save(
            org.mockito.ArgumentMatchers.any(
                com.tomato.order_dispatch_live_tracking.dispatch.DispatchJob.class
            )
        );
    }
}
