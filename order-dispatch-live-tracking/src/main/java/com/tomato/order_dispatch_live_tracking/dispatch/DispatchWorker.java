package com.tomato.order_dispatch_live_tracking.dispatch;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DispatchWorker {
    private static final Duration RIDER_ONLINE_WINDOW = Duration.ofSeconds(60);
    private static final Duration OFFER_WINDOW = Duration.ofSeconds(30);
    private static final Duration RETRY_DELAY = Duration.ofSeconds(5);
    private static final List<Order.OrderStatus> ACTIVE_ORDER_STATUSES = List.of(
        Order.OrderStatus.READY,
        Order.OrderStatus.PICKED_UP
    );

    private final ActorRepository actorRepository;
    private final OrderRepository orderRepository;
    private final DispatchJobRepository jobRepository;
    private final DispatchOfferRepository offerRepository;
    private final double searchRadiusKm;

    public DispatchWorker(
        ActorRepository actorRepository,
        OrderRepository orderRepository,
        DispatchJobRepository jobRepository,
        DispatchOfferRepository offerRepository,
        @Value("${app.dispatch.search-radius-km:5.0}") double searchRadiusKm
    ) {
        this.actorRepository = actorRepository;
        this.orderRepository = orderRepository;
        this.jobRepository = jobRepository;
        this.offerRepository = offerRepository;
        this.searchRadiusKm = searchRadiusKm;
    }

    @Scheduled(fixedDelayString = "${app.dispatch.poll-interval-ms:1000}")
    @Transactional
    public void processQueue() {
        Instant now = Instant.now();
        expireOffers(now);
        List<UUID> dueOrderIds = jobRepository.findDueJobs(
            DispatchJobStatus.QUEUED,
            now,
            PageRequest.of(0, 20)
        );
        for (UUID orderId : dueOrderIds) {
            processJob(orderId, now);
        }
    }

    private void expireOffers(Instant now) {
        List<DispatchOffer> expiredOffers = offerRepository
            .findTop100ByStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
                DispatchOfferStatus.PENDING,
                now
            );
        for (DispatchOffer candidate : expiredOffers) {
            Order order = orderRepository.findByIdForUpdate(candidate.getOrderId())
                .orElse(null);
            if (order == null) {
                continue;
            }
            DispatchOffer offer = offerRepository.findByIdForUpdate(candidate.getId())
                .orElse(null);
            if (offer == null
                || offer.getStatus() != DispatchOfferStatus.PENDING
                || offer.getExpiresAt().isAfter(now)) {
                continue;
            }
            offer.expire();
            jobRepository.findByOrderIdForUpdate(order.getId()).ifPresent(job -> {
                if (order.getStatus() == Order.OrderStatus.READY
                    && order.getRiderId() == null) {
                    job.retryAt(now);
                } else {
                    job.cancel();
                }
            });
        }
    }

    private void processJob(UUID orderId, Instant now) {
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null) {
            return;
        }
        DispatchJob job = jobRepository.findByOrderIdForUpdate(orderId).orElse(null);
        if (job == null || job.getStatus() != DispatchJobStatus.QUEUED) {
            return;
        }
        if (order.getStatus() != Order.OrderStatus.READY || order.getRiderId() != null) {
            if (order.getRiderId() != null) {
                job.assigned();
            } else {
                job.cancel();
            }
            return;
        }

        Actor restaurant = actorRepository.findByIdAndRole(
            order.getRestaurantId(),
            ActorRole.RESTAURANT
        ).orElse(null);
        if (restaurant == null || restaurant.getLatitude() == null
            || restaurant.getLongitude() == null) {
            job.retryAt(now.plus(RETRY_DELAY));
            return;
        }

        Instant onlineAfter = now.minus(RIDER_ONLINE_WINDOW);
        List<Actor> candidates = actorRepository.findByRoleAndLastLocationAtAfter(
            ActorRole.RIDER,
            onlineAfter
        );
        Map<UUID, Long> priorOffers = offerRepository.findByOrderId(orderId).stream()
            .collect(Collectors.groupingBy(
                DispatchOffer::getRiderId,
                Collectors.counting()
            ));

        List<RiderCandidate> ranked = candidates.stream()
            .filter(rider -> rider.getCapacity() != null && rider.getCapacity() > 0)
            .filter(rider -> rider.getLatitude() != null && rider.getLongitude() != null)
            .map(rider -> new RiderCandidate(
                rider.getId(),
                distanceKm(
                    restaurant.getLatitude().doubleValue(),
                    restaurant.getLongitude().doubleValue(),
                    rider.getLatitude().doubleValue(),
                    rider.getLongitude().doubleValue()
                ),
                priorOffers.getOrDefault(rider.getId(), 0L)
            ))
            .filter(candidate -> candidate.distanceKm() <= searchRadiusKm)
            .sorted(Comparator.comparingDouble(RiderCandidate::distanceKm)
                .thenComparingLong(RiderCandidate::priorOffers))
            .toList();

        for (RiderCandidate candidate : ranked) {
            Actor rider = actorRepository.findByIdForUpdate(candidate.riderId())
                .orElse(null);
            if (rider == null || rider.getRole() != ActorRole.RIDER
                || rider.getLastLocationAt() == null
                || !rider.getLastLocationAt().isAfter(onlineAfter)
                || rider.getCapacity() == null
                || rider.getCapacity() <= 0
                || rider.getLatitude() == null
                || rider.getLongitude() == null) {
                continue;
            }
            long activeOrders = orderRepository.countByRiderIdAndStatusIn(
                rider.getId(),
                ACTIVE_ORDER_STATUSES
            );
            long pendingOffers = offerRepository.countByRiderIdAndStatusAndExpiresAtAfter(
                rider.getId(),
                DispatchOfferStatus.PENDING,
                now
            );
            if (activeOrders + pendingOffers >= rider.getCapacity()) {
                continue;
            }

            offerRepository.save(new DispatchOffer(
                orderId,
                rider.getId(),
                now,
                now.plus(OFFER_WINDOW)
            ));
            job.offerCreated();
            return;
        }
        job.retryAt(now.plus(RETRY_DELAY));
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

    private record RiderCandidate(UUID riderId, double distanceKm, long priorOffers) {
    }
}
