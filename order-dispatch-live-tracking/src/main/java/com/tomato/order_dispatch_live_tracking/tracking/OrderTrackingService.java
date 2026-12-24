package com.tomato.order_dispatch_live_tracking.tracking;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentMap;

import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Service
public class OrderTrackingService {
    private static final Logger logger =
        LoggerFactory.getLogger(OrderTrackingService.class);
    private final OrderTrackingSnapshotService snapshotService;
    private final ConcurrentMap<UUID, CopyOnWriteArrayList<SseEmitter>> subscribers =
        new ConcurrentHashMap<>();

    public OrderTrackingService(OrderTrackingSnapshotService snapshotService) {
        this.snapshotService = snapshotService;
    }

    public SseEmitter subscribe(UUID orderId, UUID customerId) {
        OrderTrackingSnapshot snapshot =
            snapshotService.findForCustomer(orderId, customerId);
        SseEmitter emitter = new SseEmitter(0L);
        CopyOnWriteArrayList<SseEmitter> orderSubscribers =
            subscribers.computeIfAbsent(orderId, ignored -> new CopyOnWriteArrayList<>());
        orderSubscribers.add(emitter);
        emitter.onCompletion(() -> removeSubscriber(orderId, emitter));
        emitter.onTimeout(() -> {
            removeSubscriber(orderId, emitter);
            emitter.complete();
        });
        emitter.onError(error -> removeSubscriber(orderId, emitter));

        sendSnapshot(orderId, snapshot, emitter);
        if (isTerminal(snapshot.status())) {
            removeSubscriber(orderId, emitter);
            emitter.complete();
        }
        return emitter;
    }

    @Scheduled(fixedDelayString = "${app.tracking.poll-interval-ms:5000}")
    public void publishUpdates() {
        for (var entry : subscribers.entrySet()) {
            UUID orderId = entry.getKey();
            OrderTrackingSnapshot snapshot = snapshotService.findByOrderId(orderId)
                .orElse(null);
            if (snapshot == null) {
                completeSubscribers(orderId, new OrderNotFoundException(orderId));
                continue;
            }
            for (SseEmitter emitter : entry.getValue()) {
                sendSnapshot(orderId, snapshot, emitter);
            }
            if (isTerminal(snapshot.status())) {
                completeSubscribers(orderId, null);
            }
        }
    }

    private void sendSnapshot(
        UUID orderId,
        OrderTrackingSnapshot snapshot,
        SseEmitter emitter
    ) {
        try {
            emitter.send(SseEmitter.event()
                .name("tracking")
                .id(snapshot.updatedAt().toString())
                .data(snapshot));
        } catch (IOException exception) {
            logger.debug("Tracking client disconnected for order {}", orderId, exception);
            removeSubscriber(orderId, emitter);
            emitter.completeWithError(exception);
        } catch (IllegalStateException exception) {
            logger.debug("Tracking stream is already closed for order {}", orderId);
            removeSubscriber(orderId, emitter);
        }
    }

    private void completeSubscribers(UUID orderId, Throwable error) {
        List<SseEmitter> orderSubscribers = subscribers.remove(orderId);
        if (orderSubscribers == null) {
            return;
        }
        for (SseEmitter emitter : orderSubscribers) {
            if (error == null) {
                emitter.complete();
            } else {
                emitter.completeWithError(error);
            }
        }
    }

    private void removeSubscriber(UUID orderId, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> orderSubscribers = subscribers.get(orderId);
        if (orderSubscribers == null) {
            return;
        }
        orderSubscribers.remove(emitter);
        if (orderSubscribers.isEmpty()) {
            subscribers.remove(orderId, orderSubscribers);
        }
    }

    private boolean isTerminal(Order.OrderStatus status) {
        return status == Order.OrderStatus.DELIVERED
            || status == Order.OrderStatus.CANCELLED;
    }
}
