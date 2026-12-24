package com.tomato.order_dispatch_live_tracking.dispatch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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

class DispatchServiceTest {

    @Test
    void acceptingAnOfferAssignsRiderAndCompletesQueueJob() throws Exception {
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        DispatchJobRepository jobRepository =
            org.mockito.Mockito.mock(DispatchJobRepository.class);
        DispatchOfferRepository offerRepository =
            org.mockito.Mockito.mock(DispatchOfferRepository.class);

        UUID riderId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID offerId = UUID.randomUUID();
        Order order = readyOrder(orderId);
        Actor rider = new Actor(ActorRole.RIDER, 2, null, null);
        DispatchOffer offer = new DispatchOffer(
            orderId,
            riderId,
            Instant.now(),
            Instant.now().plusSeconds(30)
        );
        DispatchJob job = new DispatchJob(orderId, Instant.now());
        ReflectionTestUtils.setField(offer, "id", offerId);

        when(offerRepository.findById(offerId)).thenReturn(Optional.of(offer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(actorRepository.findByIdForUpdate(riderId)).thenReturn(Optional.of(rider));
        when(offerRepository.findByIdForUpdate(offerId)).thenReturn(Optional.of(offer));
        when(jobRepository.findByOrderIdForUpdate(orderId)).thenReturn(Optional.of(job));

        RiderOfferAcceptanceResponse response = new DispatchService(
            actorRepository,
            orderRepository,
            jobRepository,
            offerRepository
        ).acceptOffer(riderId, riderId, offerId);

        assertEquals(offerId, response.offerId());
        assertEquals(orderId, response.orderId());
        assertEquals("ACCEPTED", response.status());
        assertEquals(riderId, order.getRiderId());
        assertEquals(DispatchOfferStatus.ACCEPTED, offer.getStatus());
        assertEquals(DispatchJobStatus.ASSIGNED, job.getStatus());
        verify(orderRepository).countByRiderIdAndStatusIn(
            org.mockito.ArgumentMatchers.eq(riderId),
            org.mockito.ArgumentMatchers.anyList()
        );
    }

    @Test
    void riderCannotAcceptAnotherRidersOffer() {
        DispatchService service = new DispatchService(
            org.mockito.Mockito.mock(ActorRepository.class),
            org.mockito.Mockito.mock(OrderRepository.class),
            org.mockito.Mockito.mock(DispatchJobRepository.class),
            org.mockito.Mockito.mock(DispatchOfferRepository.class)
        );

        assertThrows(
            DispatchAccessDeniedException.class,
            () -> service.acceptOffer(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID())
        );
    }

    @Test
    void expiredOfferCannotBeAccepted() throws Exception {
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        DispatchJobRepository jobRepository =
            org.mockito.Mockito.mock(DispatchJobRepository.class);
        DispatchOfferRepository offerRepository =
            org.mockito.Mockito.mock(DispatchOfferRepository.class);
        UUID riderId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID offerId = UUID.randomUUID();
        Order order = readyOrder(orderId);
        Actor rider = new Actor(ActorRole.RIDER, 2, null, null);
        DispatchOffer offer = new DispatchOffer(
            orderId,
            riderId,
            Instant.now().minusSeconds(40),
            Instant.now().minusSeconds(10)
        );
        ReflectionTestUtils.setField(offer, "id", offerId);
        when(offerRepository.findById(offerId)).thenReturn(Optional.of(offer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(actorRepository.findByIdForUpdate(riderId)).thenReturn(Optional.of(rider));
        when(offerRepository.findByIdForUpdate(offerId)).thenReturn(Optional.of(offer));

        assertThrows(
            DispatchConflictException.class,
            () -> new DispatchService(
                actorRepository,
                orderRepository,
                jobRepository,
                offerRepository
            ).acceptOffer(riderId, riderId, offerId)
        );
        assertEquals(null, order.getRiderId());
        assertEquals(DispatchOfferStatus.PENDING, offer.getStatus());
    }

    private Order readyOrder(UUID id) throws Exception {
        var constructor = Order.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        Order order = constructor.newInstance();
        ReflectionTestUtils.setField(order, "id", id);
        order.markPaymentSucceeded();
        order.transitionTo(Order.OrderStatus.READY);
        return order;
    }
}
