package com.tomato.order_dispatch_live_tracking.dispatch;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorNotFoundException;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderNotFoundException;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DispatchService {
    private static final List<Order.OrderStatus> ACTIVE_ORDER_STATUSES = List.of(
        Order.OrderStatus.READY,
        Order.OrderStatus.PICKED_UP
    );

    private final ActorRepository actorRepository;
    private final OrderRepository orderRepository;
    private final DispatchJobRepository jobRepository;
    private final DispatchOfferRepository offerRepository;

    public DispatchService(
        ActorRepository actorRepository,
        OrderRepository orderRepository,
        DispatchJobRepository jobRepository,
        DispatchOfferRepository offerRepository
    ) {
        this.actorRepository = actorRepository;
        this.orderRepository = orderRepository;
        this.jobRepository = jobRepository;
        this.offerRepository = offerRepository;
    }

    @Transactional(readOnly = true)
    public RiderOffersResponse getOffers(UUID riderId, UUID authenticatedRiderId) {
        verifyRiderIdentity(riderId, authenticatedRiderId);
        requireRider(riderId);
        Instant now = Instant.now();
        List<RiderOfferResponse> offers = offerRepository
            .findByRiderIdAndStatusAndExpiresAtAfterOrderByCreatedAtAsc(
                riderId,
                DispatchOfferStatus.PENDING,
                now
            )
            .stream()
            .map(offer -> new RiderOfferResponse(offer.getId(), offer.getOrderId()))
            .toList();
        return new RiderOffersResponse(offers);
    }

    @Transactional
    public RiderOfferAcceptanceResponse acceptOffer(
        UUID riderId,
        UUID authenticatedRiderId,
        UUID offerId
    ) {
        verifyRiderIdentity(riderId, authenticatedRiderId);

        DispatchOffer offerSnapshot = offerRepository.findById(offerId)
            .orElseThrow(() -> new DispatchOfferNotFoundException(offerId));
        DispatchJob job = jobRepository.findByOrderIdForUpdate(offerSnapshot.getOrderId())
            .orElseThrow(() -> new DispatchConflictException(
                "Dispatch job is no longer available"
            ));
        Order order = orderRepository.findByIdForUpdate(offerSnapshot.getOrderId())
            .orElseThrow(() -> new OrderNotFoundException(offerSnapshot.getOrderId()));
        Actor rider = actorRepository.findByIdForUpdate(riderId)
            .filter(actor -> actor.getRole() == ActorRole.RIDER)
            .orElseThrow(() -> new ActorNotFoundException("Rider"));
        DispatchOffer offer = offerRepository.findByIdForUpdate(offerId)
            .orElseThrow(() -> new DispatchOfferNotFoundException(offerId));

        if (!offer.getRiderId().equals(riderId)) {
            throw new DispatchAccessDeniedException();
        }
        Instant now = Instant.now();
        if (offer.getStatus() != DispatchOfferStatus.PENDING
            || !offer.getExpiresAt().isAfter(now)) {
            throw new DispatchConflictException("Dispatch offer is no longer available");
        }
        if (order.getStatus() != Order.OrderStatus.READY || order.getRiderId() != null) {
            throw new DispatchConflictException("Order is no longer available for assignment");
        }

        long activeOrders = orderRepository.countByRiderIdAndStatusIn(
            riderId,
            ACTIVE_ORDER_STATUSES
        );
        if (rider.getCapacity() == null
            || rider.getCapacity() <= 0
            || activeOrders >= rider.getCapacity()) {
            throw new DispatchConflictException("Rider has reached their active order capacity");
        }

        order.assignRider(riderId);
        offer.accept();
        job.assigned();
        return new RiderOfferAcceptanceResponse(
            offer.getId(),
            order.getId(),
            DispatchOfferStatus.ACCEPTED.name()
        );
    }

    private void verifyRiderIdentity(UUID riderId, UUID authenticatedRiderId) {
        if (!riderId.equals(authenticatedRiderId)) {
            throw new DispatchAccessDeniedException();
        }
    }

    private void requireRider(UUID riderId) {
        actorRepository.findByIdAndRole(riderId, ActorRole.RIDER)
            .orElseThrow(() -> new ActorNotFoundException("Rider"));
    }
}
