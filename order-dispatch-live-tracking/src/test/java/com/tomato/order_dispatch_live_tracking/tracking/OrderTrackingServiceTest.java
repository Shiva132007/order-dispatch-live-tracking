package com.tomato.order_dispatch_live_tracking.tracking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class OrderTrackingServiceTest {

    @Test
    void reportsRiderLocationAndEstimatedTravelTimeWhenRiderIsOnline() throws Exception {
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        UUID customerId = UUID.randomUUID();
        UUID riderId = UUID.randomUUID();
        Instant locationTime = Instant.now();
        Actor rider = actor(
            riderId,
            ActorRole.RIDER,
            "0",
            "0.01",
            locationTime
        );
        Actor customer = actor(
            customerId,
            ActorRole.CUSTOMER,
            "0",
            "0.02",
            locationTime
        );
        UUID restaurantId = UUID.randomUUID();
        Actor restaurant = actor(
            restaurantId,
            ActorRole.RESTAURANT,
            "0",
            "0",
            locationTime
        );
        when(actorRepository.findByIdAndRole(riderId, ActorRole.RIDER))
            .thenReturn(Optional.of(rider));
        when(actorRepository.findByIdAndRole(customerId, ActorRole.CUSTOMER))
            .thenReturn(Optional.of(customer));
        when(actorRepository.findByIdAndRole(restaurantId, ActorRole.RESTAURANT))
            .thenReturn(Optional.of(restaurant));

        OrderTrackingSnapshot snapshot = snapshotService(actorRepository).snapshotFor(
            order(UUID.randomUUID(), customerId, restaurantId, riderId)
        );

        assertEquals(Order.OrderStatus.READY, snapshot.status());
        assertEquals(riderId, snapshot.riderLocation().riderId());
        assertTrue(snapshot.riderLocation().online());
        assertEquals(9, snapshot.etaMinutes());
    }

    @Test
    void marksStaleRiderOfflineAndOmitsEta() throws Exception {
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        UUID customerId = UUID.randomUUID();
        UUID riderId = UUID.randomUUID();
        Actor rider = actor(
            riderId,
            ActorRole.RIDER,
            "0",
            "0.01",
            Instant.now().minusSeconds(61)
        );
        when(actorRepository.findByIdAndRole(riderId, ActorRole.RIDER))
            .thenReturn(Optional.of(rider));

        OrderTrackingSnapshot snapshot = snapshotService(actorRepository).snapshotFor(
            order(UUID.randomUUID(), customerId, UUID.randomUUID(), riderId)
        );

        assertFalse(snapshot.riderLocation().online());
        assertNull(snapshot.etaMinutes());
    }

    @Test
    void omitsEtaForDeliveredAndCancelledOrders() throws Exception {
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        UUID customerId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();
        UUID riderId = UUID.randomUUID();
        Instant locationTime = Instant.now();
        Actor rider = actor(riderId, ActorRole.RIDER, "0", "0.01", locationTime);
        Actor customer = actor(customerId, ActorRole.CUSTOMER, "0", "0.02", locationTime);
        Actor restaurant = actor(restaurantId, ActorRole.RESTAURANT, "0", "0", locationTime);
        when(actorRepository.findByIdAndRole(riderId, ActorRole.RIDER))
            .thenReturn(Optional.of(rider));
        when(actorRepository.findByIdAndRole(customerId, ActorRole.CUSTOMER))
            .thenReturn(Optional.of(customer));
        when(actorRepository.findByIdAndRole(restaurantId, ActorRole.RESTAURANT))
            .thenReturn(Optional.of(restaurant));

        Order delivered = order(UUID.randomUUID(), customerId, restaurantId, riderId);
        delivered.transitionTo(Order.OrderStatus.PICKED_UP);
        delivered.transitionTo(Order.OrderStatus.DELIVERED);
        Order cancelled = order(UUID.randomUUID(), customerId, restaurantId, riderId);
        cancelled.transitionTo(Order.OrderStatus.CANCELLED);

        OrderTrackingSnapshotService service = snapshotService(actorRepository);
        assertNull(service.snapshotFor(delivered).etaMinutes());
        assertNull(service.snapshotFor(cancelled).etaMinutes());
    }

    private OrderTrackingSnapshotService snapshotService(ActorRepository actorRepository) {
        return new OrderTrackingSnapshotService(
            org.mockito.Mockito.mock(OrderRepository.class),
            actorRepository
        );
    }

    private Order order(
        UUID id,
        UUID customerId,
        UUID restaurantId,
        UUID riderId
    ) throws Exception {
        var constructor = Order.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        Order order = constructor.newInstance();
        ReflectionTestUtils.setField(order, "id", id);
        order.setCustomerId(customerId);
        order.setRestaurantId(restaurantId);
        order.markPaymentSucceeded();
        order.transitionTo(Order.OrderStatus.READY);
        order.assignRider(riderId);
        return order;
    }

    private Actor actor(
        UUID id,
        ActorRole role,
        String latitude,
        String longitude,
        Instant locationTime
    ) {
        Actor actor = new Actor(
            role,
            role == ActorRole.RIDER ? 2 : null,
            new BigDecimal(latitude),
            new BigDecimal(longitude)
        );
        ReflectionTestUtils.setField(actor, "id", id);
        actor.updateLocation(
            new BigDecimal(latitude),
            new BigDecimal(longitude),
            locationTime
        );
        return actor;
    }
}
