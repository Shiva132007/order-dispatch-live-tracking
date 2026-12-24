package com.tomato.order_dispatch_live_tracking.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.ActorNotFoundException;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchJobRepository;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

class OrderServiceTest {

    @Test
    void concurrentDuplicateKeyReturnsTheWinningOrder() {
        OrderRepository repository = org.mockito.Mockito.mock(OrderRepository.class);
        UUID customerId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();
        ActorRepository actorRepository =
            validActors(customerId, restaurantId);
        OrderService service = new OrderService(
            repository,
            actorRepository,
            org.mockito.Mockito.mock(DispatchJobRepository.class)
        );
        UUID orderId = UUID.randomUUID();
        String key = "same-request";
        CreateOrderRequest request =
            new CreateOrderRequest(restaurantId, new BigDecimal("25.50"));
        Order winner = order(orderId, customerId, restaurantId, request.total(), key);

        when(repository.findByCustomerIdAndIdempotencyKey(customerId, key))
            .thenReturn(Optional.empty(), Optional.of(winner));
        when(repository.saveAndFlush(any(Order.class)))
            .thenThrow(new DataIntegrityViolationException("duplicate idempotency key"));

        OrderResponse response = service.createOrder(customerId, request, key);

        assertEquals(orderId, response.id());
        assertEquals(new BigDecimal("25.50"), response.total());
    }

    @Test
    void rejectsReusingKeyWithDifferentOrderPayload() {
        OrderRepository repository = org.mockito.Mockito.mock(OrderRepository.class);
        UUID customerId = UUID.randomUUID();
        String key = "already-used";
        UUID restaurantId = UUID.randomUUID();
        ActorRepository actorRepository =
            validActors(customerId, restaurantId);
        OrderService service = new OrderService(
            repository,
            actorRepository,
            org.mockito.Mockito.mock(DispatchJobRepository.class)
        );
        Order existing = order(
            UUID.randomUUID(),
            customerId,
            restaurantId,
            new BigDecimal("25.50"),
            key
        );
        when(repository.findByCustomerIdAndIdempotencyKey(customerId, key))
            .thenReturn(Optional.of(existing));

        CreateOrderRequest differentRequest = new CreateOrderRequest(
            restaurantId,
            new BigDecimal("30.00")
        );

        assertThrows(
            IdempotencyConflictException.class,
            () -> service.createOrder(customerId, differentRequest, key)
        );
    }

    @Test
    void rejectsOrderForUnknownRestaurantActor() {
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        UUID customerId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();
        when(actorRepository.existsByIdAndRole(customerId, ActorRole.CUSTOMER))
            .thenReturn(true);
        when(actorRepository.existsByIdAndRole(restaurantId, ActorRole.RESTAURANT))
            .thenReturn(false);
        OrderService service = new OrderService(
            orderRepository,
            actorRepository,
            org.mockito.Mockito.mock(DispatchJobRepository.class)
        );

        assertThrows(
            ActorNotFoundException.class,
            () -> service.createOrder(
                customerId,
                new CreateOrderRequest(restaurantId, new BigDecimal("25.50")),
                "new-key"
            )
        );
    }

    @Test
    void orderLookupIsScopedToTheAuthenticatedRoleOwner() {
        OrderRepository repository = org.mockito.Mockito.mock(OrderRepository.class);
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();
        UUID riderId = UUID.randomUUID();
        Order order = order(
            orderId,
            customerId,
            restaurantId,
            new BigDecimal("25.50"),
            "owner-check"
        );
        order.assignRider(riderId);
        when(repository.findById(orderId)).thenReturn(Optional.of(order));
        OrderService service = new OrderService(
            repository,
            org.mockito.Mockito.mock(ActorRepository.class),
            org.mockito.Mockito.mock(DispatchJobRepository.class)
        );

        assertTrue(service.getOrderForActor(
            orderId,
            customerId,
            ActorRole.CUSTOMER
        ).isPresent());
        assertTrue(service.getOrderForActor(
            orderId,
            restaurantId,
            ActorRole.RESTAURANT
        ).isPresent());
        assertTrue(service.getOrderForActor(
            orderId,
            riderId,
            ActorRole.RIDER
        ).isPresent());
        assertTrue(service.getOrderForActor(
            orderId,
            UUID.randomUUID(),
            ActorRole.ADMIN
        ).isPresent());
        assertFalse(service.getOrderForActor(
            orderId,
            UUID.randomUUID(),
            ActorRole.CUSTOMER
        ).isPresent());
    }

    private ActorRepository validActors(UUID customerId, UUID restaurantId) {
        ActorRepository actorRepository =
            org.mockito.Mockito.mock(ActorRepository.class);
        when(actorRepository.existsByIdAndRole(customerId, ActorRole.CUSTOMER))
            .thenReturn(true);
        when(actorRepository.existsByIdAndRole(restaurantId, ActorRole.RESTAURANT))
            .thenReturn(true);
        return actorRepository;
    }

    private Order order(
        UUID id,
        UUID customerId,
        UUID restaurantId,
        BigDecimal total,
        String idempotencyKey
    ) {
        Order order = new Order();
        ReflectionTestUtils.setField(order, "id", id);
        order.setCustomerId(customerId);
        order.setRestaurantId(restaurantId);
        order.setTotal(total);
        order.setIdempotencyKey(idempotencyKey);
        return order;
    }
}
