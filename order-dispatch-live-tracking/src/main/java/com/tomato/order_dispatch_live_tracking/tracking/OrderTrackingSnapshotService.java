package com.tomato.order_dispatch_live_tracking.tracking;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderNotFoundException;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderTrackingSnapshotService {
    private static final Duration RIDER_ONLINE_WINDOW = Duration.ofSeconds(60);
    private static final double AVERAGE_SPEED_KM_PER_HOUR = 25.0;

    private final OrderRepository orderRepository;
    private final ActorRepository actorRepository;

    public OrderTrackingSnapshotService(
        OrderRepository orderRepository,
        ActorRepository actorRepository
    ) {
        this.orderRepository = orderRepository;
        this.actorRepository = actorRepository;
    }

    @Transactional(readOnly = true)
    public OrderTrackingSnapshot findForCustomer(UUID orderId, UUID customerId) {
        Order order = orderRepository.findByIdAndCustomerId(orderId, customerId)
            .orElseThrow(() -> new OrderNotFoundException(orderId));
        return snapshotFor(order);
    }

    @Transactional(readOnly = true)
    public Optional<OrderTrackingSnapshot> findByOrderId(UUID orderId) {
        return orderRepository.findById(orderId).map(this::snapshotFor);
    }

    OrderTrackingSnapshot snapshotFor(Order order) {
        Instant now = Instant.now();
        RiderLocationSnapshot riderLocation = null;
        Integer etaMinutes = null;
        boolean terminal = order.getStatus() == Order.OrderStatus.DELIVERED
            || order.getStatus() == Order.OrderStatus.CANCELLED;
        if (order.getRiderId() != null) {
            Actor rider = actorRepository.findByIdAndRole(
                order.getRiderId(),
                ActorRole.RIDER
            ).orElse(null);
            if (rider != null && rider.getLatitude() != null && rider.getLongitude() != null) {
                boolean online = rider.getLastLocationAt() != null
                    && rider.getLastLocationAt().isAfter(now.minus(RIDER_ONLINE_WINDOW));
                riderLocation = new RiderLocationSnapshot(
                    rider.getId(),
                    rider.getLatitude(),
                    rider.getLongitude(),
                    rider.getLastLocationAt(),
                    online
                );
                if (online && !terminal) {
                    etaMinutes = estimateEta(order, rider);
                }
            }
        }
        return new OrderTrackingSnapshot(
            order.getId(),
            order.getStatus(),
            riderLocation,
            etaMinutes,
            now
        );
    }

    private Integer estimateEta(Order order, Actor rider) {
        Actor customer = actorRepository.findByIdAndRole(
            order.getCustomerId(),
            ActorRole.CUSTOMER
        )
            .orElse(null);
        if (customer == null || customer.getLatitude() == null || customer.getLongitude() == null) {
            return null;
        }
        double distanceKm;
        if (order.getStatus() == Order.OrderStatus.READY) {
            Actor restaurant = actorRepository.findByIdAndRole(
                order.getRestaurantId(),
                ActorRole.RESTAURANT
            ).orElse(null);
            if (restaurant == null || restaurant.getLatitude() == null
                || restaurant.getLongitude() == null) {
                return null;
            }
            distanceKm = distanceKm(
                rider.getLatitude().doubleValue(),
                rider.getLongitude().doubleValue(),
                restaurant.getLatitude().doubleValue(),
                restaurant.getLongitude().doubleValue()
            );
            distanceKm += distanceKm(
                restaurant.getLatitude().doubleValue(),
                restaurant.getLongitude().doubleValue(),
                customer.getLatitude().doubleValue(),
                customer.getLongitude().doubleValue()
            );
        } else {
            distanceKm = distanceKm(
                rider.getLatitude().doubleValue(),
                rider.getLongitude().doubleValue(),
                customer.getLatitude().doubleValue(),
                customer.getLongitude().doubleValue()
            );
        }
        return (int) Math.ceil(distanceKm / AVERAGE_SPEED_KM_PER_HOUR * 60);
    }

    private double distanceKm(
        double fromLatitude,
        double fromLongitude,
        double toLatitude,
        double toLongitude
    ) {
        double latitudeDelta = Math.toRadians(toLatitude - fromLatitude);
        double longitudeDelta = Math.toRadians(toLongitude - fromLongitude);
        double haversine = Math.sin(latitudeDelta / 2) * Math.sin(latitudeDelta / 2)
            + Math.cos(Math.toRadians(fromLatitude))
                * Math.cos(Math.toRadians(toLatitude))
                * Math.sin(longitudeDelta / 2) * Math.sin(longitudeDelta / 2);
        haversine = Math.min(1.0, Math.max(0.0, haversine));
        return 6371 * 2 * Math.atan2(Math.sqrt(haversine), Math.sqrt(1 - haversine));
    }
}
