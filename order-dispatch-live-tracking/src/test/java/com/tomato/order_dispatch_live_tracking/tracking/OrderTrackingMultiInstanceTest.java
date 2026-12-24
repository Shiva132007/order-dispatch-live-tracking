package com.tomato.order_dispatch_live_tracking.tracking;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentMap;

import com.tomato.order_dispatch_live_tracking.order.Order;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

class OrderTrackingMultiInstanceTest {
    @Test
    void eachInstancePublishesSnapshotsReadFromTheSharedStore() throws Exception {
        OrderTrackingSnapshotService sharedSnapshotService =
            mock(OrderTrackingSnapshotService.class);
        UUID orderId = UUID.randomUUID();
        OrderTrackingSnapshot persistedSnapshot = new OrderTrackingSnapshot(
            orderId,
            Order.OrderStatus.PICKED_UP,
            null,
            null,
            Instant.now()
        );
        when(sharedSnapshotService.findByOrderId(orderId))
            .thenReturn(Optional.of(persistedSnapshot));

        OrderTrackingService firstInstance =
            new OrderTrackingService(sharedSnapshotService);
        OrderTrackingService secondInstance =
            new OrderTrackingService(sharedSnapshotService);
        SseEmitter firstEmitter = mock(SseEmitter.class);
        SseEmitter secondEmitter = mock(SseEmitter.class);
        registerSubscriber(firstInstance, orderId, firstEmitter);
        registerSubscriber(secondInstance, orderId, secondEmitter);

        firstInstance.publishUpdates();
        secondInstance.publishUpdates();

        verify(sharedSnapshotService, org.mockito.Mockito.times(2))
            .findByOrderId(orderId);
        verify(firstEmitter).send(any(SseEmitter.SseEventBuilder.class));
        verify(secondEmitter).send(any(SseEmitter.SseEventBuilder.class));
    }

    private void registerSubscriber(
        OrderTrackingService instance,
        UUID orderId,
        SseEmitter emitter
    ) {
        ConcurrentMap<UUID, CopyOnWriteArrayList<SseEmitter>> subscribers =
            new ConcurrentHashMap<>();
        subscribers.put(
            orderId,
            new CopyOnWriteArrayList<>(List.of(emitter))
        );
        ReflectionTestUtils.setField(instance, "subscribers", subscribers);
    }
}
