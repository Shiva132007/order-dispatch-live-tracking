package com.tomato.order_dispatch_live_tracking.dispatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

class DispatchWorkerTest {

    @Test
    void offersReadyOrderToNearestOnlineRider() {
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        DispatchJobRepository jobRepository =
            org.mockito.Mockito.mock(DispatchJobRepository.class);
        DispatchOfferRepository offerRepository =
            org.mockito.Mockito.mock(DispatchOfferRepository.class);

        UUID orderId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();
        UUID nearerRiderId = UUID.randomUUID();
        UUID fartherRiderId = UUID.randomUUID();
        Instant now = Instant.now();

        Order order = readyOrder(orderId, restaurantId);
        DispatchJob job = new DispatchJob(orderId, now);
        Actor restaurant = actor(
            restaurantId,
            ActorRole.RESTAURANT,
            null,
            "0",
            "0",
            now
        );
        Actor nearerRider = actor(
            nearerRiderId,
            ActorRole.RIDER,
            2,
            "0",
            "0.01",
            now
        );
        Actor fartherRider = actor(
            fartherRiderId,
            ActorRole.RIDER,
            2,
            "0",
            "0.02",
            now
        );

        when(jobRepository.findDueJobs(
            eq(DispatchJobStatus.QUEUED),
            any(Instant.class),
            any(Pageable.class)
        )).thenReturn(List.of(orderId));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(jobRepository.findByOrderIdForUpdate(orderId)).thenReturn(Optional.of(job));
        when(actorRepository.findByIdAndRole(restaurantId, ActorRole.RESTAURANT))
            .thenReturn(Optional.of(restaurant));
        when(actorRepository.findByRoleAndLastLocationAtAfter(
            eq(ActorRole.RIDER),
            any(Instant.class)
        )).thenReturn(List.of(fartherRider, nearerRider));
        when(offerRepository.findByOrderId(orderId)).thenReturn(List.of(
            new DispatchOffer(orderId, nearerRiderId, now.minusSeconds(60), now)
        ));
        when(actorRepository.findByIdForUpdate(nearerRiderId))
            .thenReturn(Optional.of(nearerRider));

        DispatchWorker worker = new DispatchWorker(
            actorRepository,
            orderRepository,
            jobRepository,
            offerRepository,
            5.0
        );
        worker.processQueue();

        ArgumentCaptor<DispatchOffer> offerCaptor =
            ArgumentCaptor.forClass(DispatchOffer.class);
        verify(offerRepository).save(offerCaptor.capture());
        DispatchOffer savedOffer = offerCaptor.getValue();
        assertEquals(orderId, savedOffer.getOrderId());
        assertEquals(nearerRiderId, savedOffer.getRiderId());
        assertEquals(DispatchOfferStatus.PENDING, savedOffer.getStatus());
        assertEquals(DispatchJobStatus.OFFERED, job.getStatus());
    }

    @Test
    void doesNotOfferAnotherOrderWhenRiderCapacityIsFull() {
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        DispatchJobRepository jobRepository =
            org.mockito.Mockito.mock(DispatchJobRepository.class);
        DispatchOfferRepository offerRepository =
            org.mockito.Mockito.mock(DispatchOfferRepository.class);

        UUID orderId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();
        UUID riderId = UUID.randomUUID();
        Instant now = Instant.now();
        Order order = readyOrder(orderId, restaurantId);
        DispatchJob job = new DispatchJob(orderId, now);
        Actor restaurant = actor(
            restaurantId,
            ActorRole.RESTAURANT,
            null,
            "0",
            "0",
            now
        );
        Actor rider = actor(riderId, ActorRole.RIDER, 1, "0", "0.01", now);

        when(jobRepository.findDueJobs(
            eq(DispatchJobStatus.QUEUED),
            any(Instant.class),
            any(Pageable.class)
        )).thenReturn(List.of(orderId));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(jobRepository.findByOrderIdForUpdate(orderId)).thenReturn(Optional.of(job));
        when(actorRepository.findByIdAndRole(restaurantId, ActorRole.RESTAURANT))
            .thenReturn(Optional.of(restaurant));
        when(actorRepository.findByRoleAndLastLocationAtAfter(
            eq(ActorRole.RIDER),
            any(Instant.class)
        )).thenReturn(List.of(rider));
        when(actorRepository.findByIdForUpdate(riderId)).thenReturn(Optional.of(rider));
        when(orderRepository.countByRiderIdAndStatusIn(
            eq(riderId),
            any()
        )).thenReturn(1L);
        when(offerRepository.findByOrderId(orderId)).thenReturn(List.of());

        new DispatchWorker(
            actorRepository,
            orderRepository,
            jobRepository,
            offerRepository,
            5.0
        ).processQueue();

        verify(offerRepository, never()).save(any(DispatchOffer.class));
        assertEquals(DispatchJobStatus.QUEUED, job.getStatus());
    }

    private Order readyOrder(UUID orderId, UUID restaurantId) {
        Order order;
        try {
            var orderConstructor = Order.class.getDeclaredConstructor();
            orderConstructor.setAccessible(true);
            order = orderConstructor.newInstance();
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
        ReflectionTestUtils.setField(order, "id", orderId);
        order.setRestaurantId(restaurantId);
        order.markPaymentSucceeded();
        order.transitionTo(Order.OrderStatus.READY);
        return order;
    }

    private Actor actor(
        UUID id,
        ActorRole role,
        Integer capacity,
        String latitude,
        String longitude,
        Instant lastLocationAt
    ) {
        Actor actor = new Actor(
            role,
            capacity,
            latitude == null ? null : new BigDecimal(latitude),
            longitude == null ? null : new BigDecimal(longitude)
        );
        ReflectionTestUtils.setField(actor, "id", id);
        ReflectionTestUtils.setField(actor, "lastLocationAt", lastLocationAt);
        return actor;
    }
}
