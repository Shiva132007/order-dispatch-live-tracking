package com.tomato.order_dispatch_live_tracking.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.dispatch.DispatchJob;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchJobRepository;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchOfferRepository;
import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import com.tomato.order_dispatch_live_tracking.tracking.OrderTrackingSnapshot;
import com.tomato.order_dispatch_live_tracking.tracking.OrderTrackingSnapshotService;
import com.tomato.order_dispatch_live_tracking.tracking.RiderLocationSnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SupportServiceTest {
    @Test
    void explainsWhereFromStoredOrderAndTrackingData() {
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        OrderTrackingSnapshotService trackingService =
            org.mockito.Mockito.mock(OrderTrackingSnapshotService.class);
        DispatchJobRepository jobRepository =
            org.mockito.Mockito.mock(DispatchJobRepository.class);
        DispatchOfferRepository offerRepository =
            org.mockito.Mockito.mock(DispatchOfferRepository.class);
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = order(orderId, customerId, true, Instant.now());
        RiderLocationSnapshot location = new RiderLocationSnapshot(
            UUID.randomUUID(),
            new BigDecimal("12.971600"),
            new BigDecimal("77.594600"),
            Instant.now(),
            true
        );
        OrderTrackingSnapshot snapshot = new OrderTrackingSnapshot(
            orderId,
            Order.OrderStatus.READY,
            location,
            8,
            Instant.now()
        );
        when(orderRepository.findByIdAndCustomerId(orderId, customerId))
            .thenReturn(Optional.of(order));
        when(trackingService.findForCustomer(orderId, customerId)).thenReturn(snapshot);
        when(jobRepository.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(offerRepository.findByOrderId(orderId)).thenReturn(java.util.List.of());

        SupportAskResponse response = new SupportService(
            orderRepository,
            trackingService,
            jobRepository,
            offerRepository,
            30
        ).ask(customerId, new SupportAskRequest(orderId, "Where is my order?"));

        assertEquals(Order.OrderStatus.READY, response.status());
        assertEquals("RIDER_ASSIGNED", response.delayReason());
        assertEquals(8, response.etaMinutes());
        assertTrue(response.answer().contains("12.971600"));
        assertTrue(response.answer().contains("77.594600"));
    }

    @Test
    void classifiesReadyOrderWithoutRiderAndDoesNotInventStageTiming() {
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        OrderTrackingSnapshotService trackingService =
            org.mockito.Mockito.mock(OrderTrackingSnapshotService.class);
        DispatchJobRepository jobRepository =
            org.mockito.Mockito.mock(DispatchJobRepository.class);
        DispatchOfferRepository offerRepository =
            org.mockito.Mockito.mock(DispatchOfferRepository.class);
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = order(orderId, customerId, false, Instant.now().minusSeconds(3600));
        OrderTrackingSnapshot snapshot = new OrderTrackingSnapshot(
            orderId,
            Order.OrderStatus.READY,
            null,
            null,
            Instant.now()
        );
        when(orderRepository.findByIdAndCustomerId(orderId, customerId))
            .thenReturn(Optional.of(order));
        when(trackingService.findForCustomer(orderId, customerId)).thenReturn(snapshot);
        when(jobRepository.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(offerRepository.findByOrderId(orderId)).thenReturn(java.util.List.of());

        SupportAskResponse response = new SupportService(
            orderRepository,
            trackingService,
            jobRepository,
            offerRepository,
            30
        ).ask(customerId, new SupportAskRequest(orderId, "Why is it late?"));

        assertEquals("DISPATCH_JOB_MISSING", response.delayReason());
        assertTrue(response.answer().contains("cannot verify"));
        assertTrue(response.evidence().contains("No rider is assigned to the order"));
        assertTrue(response.evidence().contains(
            "No dispatch job is recorded for this ready order"
        ));
    }

    @Test
    void reportsQueuedDispatchStateFromPersistedJobEvidence() {
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        OrderTrackingSnapshotService trackingService =
            org.mockito.Mockito.mock(OrderTrackingSnapshotService.class);
        DispatchJobRepository jobRepository =
            org.mockito.Mockito.mock(DispatchJobRepository.class);
        DispatchOfferRepository offerRepository =
            org.mockito.Mockito.mock(DispatchOfferRepository.class);
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = order(orderId, customerId, false, Instant.now());
        OrderTrackingSnapshot snapshot = new OrderTrackingSnapshot(
            orderId,
            Order.OrderStatus.READY,
            null,
            null,
            Instant.now()
        );
        DispatchJob job = new DispatchJob(orderId, Instant.now());
        when(orderRepository.findByIdAndCustomerId(orderId, customerId))
            .thenReturn(Optional.of(order));
        when(trackingService.findForCustomer(orderId, customerId)).thenReturn(snapshot);
        when(jobRepository.findByOrderId(orderId)).thenReturn(Optional.of(job));
        when(offerRepository.findByOrderId(orderId)).thenReturn(java.util.List.of());

        SupportAskResponse response = new SupportService(
            orderRepository,
            trackingService,
            jobRepository,
            offerRepository,
            30
        ).ask(customerId, new SupportAskRequest(orderId, "Why is this order late?"));

        assertEquals("DISPATCH_QUEUED", response.delayReason());
        assertTrue(response.evidence().contains("Dispatch job status: QUEUED"));
    }

    @Test
    void reportsUnavailableLocationWhenAssignedRiderHasNeverPinged() {
        OrderRepository orderRepository = org.mockito.Mockito.mock(OrderRepository.class);
        OrderTrackingSnapshotService trackingService =
            org.mockito.Mockito.mock(OrderTrackingSnapshotService.class);
        DispatchJobRepository jobRepository =
            org.mockito.Mockito.mock(DispatchJobRepository.class);
        DispatchOfferRepository offerRepository =
            org.mockito.Mockito.mock(DispatchOfferRepository.class);
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        Order order = order(orderId, customerId, true, Instant.now());
        OrderTrackingSnapshot snapshot = new OrderTrackingSnapshot(
            orderId,
            Order.OrderStatus.READY,
            null,
            null,
            Instant.now()
        );
        when(orderRepository.findByIdAndCustomerId(orderId, customerId))
            .thenReturn(Optional.of(order));
        when(trackingService.findForCustomer(orderId, customerId)).thenReturn(snapshot);
        when(jobRepository.findByOrderId(orderId)).thenReturn(Optional.empty());
        when(offerRepository.findByOrderId(orderId)).thenReturn(java.util.List.of());

        SupportAskResponse response = new SupportService(
            orderRepository,
            trackingService,
            jobRepository,
            offerRepository,
            30
        ).ask(customerId, new SupportAskRequest(orderId, "Where is my order?"));

        assertTrue(response.answer().contains("no rider location has been recorded"));
        assertTrue(response.answer().contains("ETA are unavailable"));
    }

    private Order order(UUID orderId, UUID customerId, boolean assigned, Instant createdAt) {
        Order order;
        try {
            var constructor = Order.class.getDeclaredConstructor();
            constructor.setAccessible(true);
            order = constructor.newInstance();
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(exception);
        }
        ReflectionTestUtils.setField(order, "id", orderId);
        ReflectionTestUtils.setField(order, "customerId", customerId);
        ReflectionTestUtils.setField(order, "createdAt", createdAt);
        if (assigned) {
            order.assignRider(UUID.randomUUID());
        }
        order.markPaymentSucceeded();
        order.transitionTo(Order.OrderStatus.READY);
        return order;
    }
}
