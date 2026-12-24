package com.tomato.order_dispatch_live_tracking.support;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.dispatch.DispatchJob;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchJobRepository;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchJobStatus;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchOffer;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchOfferRepository;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchOfferStatus;
import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderNotFoundException;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import com.tomato.order_dispatch_live_tracking.payment.PaymentStatus;
import com.tomato.order_dispatch_live_tracking.tracking.OrderTrackingSnapshot;
import com.tomato.order_dispatch_live_tracking.tracking.OrderTrackingSnapshotService;
import com.tomato.order_dispatch_live_tracking.tracking.RiderLocationSnapshot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupportService {
    private final OrderRepository orderRepository;
    private final OrderTrackingSnapshotService trackingSnapshotService;
    private final DispatchJobRepository dispatchJobRepository;
    private final DispatchOfferRepository dispatchOfferRepository;
    private final Duration lateThreshold;

    public SupportService(
        OrderRepository orderRepository,
        OrderTrackingSnapshotService trackingSnapshotService,
        DispatchJobRepository dispatchJobRepository,
        DispatchOfferRepository dispatchOfferRepository,
        @Value("${app.support.late-threshold-minutes:30}") long lateThresholdMinutes
    ) {
        this.orderRepository = orderRepository;
        this.trackingSnapshotService = trackingSnapshotService;
        this.dispatchJobRepository = dispatchJobRepository;
        this.dispatchOfferRepository = dispatchOfferRepository;
        this.lateThreshold = Duration.ofMinutes(Math.max(1, lateThresholdMinutes));
    }

    @Transactional(readOnly = true)
    public SupportAskResponse ask(UUID customerId, SupportAskRequest request) {
        Order order = orderRepository.findByIdAndCustomerId(request.orderId(), customerId)
            .orElseThrow(() -> new OrderNotFoundException(request.orderId()));
        String question = request.question().trim().toLowerCase(Locale.ROOT);
        OrderTrackingSnapshot tracking = trackingSnapshotService
            .findForCustomer(order.getId(), customerId);
        DispatchJob dispatchJob = dispatchJobRepository.findByOrderId(order.getId())
            .orElse(null);
        List<DispatchOffer> offers = dispatchOfferRepository.findByOrderId(order.getId());
        List<String> evidence = new ArrayList<>();
        evidence.add("Stored order status: " + order.getStatus());
        evidence.add("Payment status: " + order.getPaymentStatus());
        evidence.add("Order created at: " + order.getCreatedAt());
        if (dispatchJob != null) {
            evidence.add("Dispatch job status: " + dispatchJob.getStatus());
        } else if (order.getStatus() == Order.OrderStatus.READY
            && order.getRiderId() == null) {
            evidence.add("No dispatch job is recorded for this ready order");
        }
        long pendingOffers = offers.stream()
            .filter(offer -> offer.getStatus() == DispatchOfferStatus.PENDING)
            .count();
        long expiredOffers = offers.stream()
            .filter(offer -> offer.getStatus() == DispatchOfferStatus.EXPIRED)
            .count();
        if (!offers.isEmpty()) {
            evidence.add("Dispatch offers recorded: " + offers.size()
                + " (pending: " + pendingOffers + ", expired: " + expiredOffers + ")");
        }
        String reason = classifyDelay(order, tracking, dispatchJob, evidence);

        if (asksWhere(question)) {
            return new SupportAskResponse(
                order.getId(),
                order.getStatus(),
                whereAnswer(order, tracking),
                reason,
                List.copyOf(evidence),
                tracking.etaMinutes()
            );
        }
        if (asksWhyLate(question)) {
            String answer = Duration.between(order.getCreatedAt(), Instant.now())
                .compareTo(lateThreshold) >= 0
                ? "The order has been open beyond the configured support threshold. "
                    + "The recorded dispatch state is " + reason + ". "
                    + "Order data does not include per-stage timestamps, so I cannot verify "
                    + "how long the current stage has taken."
                : "I can't confirm that the order is late from the available data. "
                    + "Its recorded status is " + order.getStatus() + ". "
                    + "The current operational state is " + reason + ".";
            return new SupportAskResponse(
                order.getId(),
                order.getStatus(),
                answer,
                reason,
                List.copyOf(evidence),
                tracking.etaMinutes()
            );
        }

        return new SupportAskResponse(
            order.getId(),
            order.getStatus(),
            "I can help with this order's current location or delay status. "
                + "Please ask where the order is or why it is late.",
            reason,
            List.copyOf(evidence),
            tracking.etaMinutes()
        );
    }

    private String classifyDelay(
        Order order,
        OrderTrackingSnapshot tracking,
        DispatchJob dispatchJob,
        List<String> evidence
    ) {
        if (order.getStatus() == Order.OrderStatus.CANCELLED) {
            return "CANCELLED";
        }
        if (order.getStatus() == Order.OrderStatus.DELIVERED) {
            return "DELIVERED";
        }
        if (order.getStatus() == Order.OrderStatus.PLACED
            && order.getPaymentStatus() == PaymentStatus.PENDING) {
            return "PAYMENT_CONFIRMATION_PENDING";
        }
        if (order.getStatus() == Order.OrderStatus.PLACED) {
            return "RESTAURANT_ACCEPTANCE_PENDING";
        }
        if (order.getStatus() == Order.OrderStatus.ACCEPTED) {
            return "RESTAURANT_PREPARATION";
        }
        if (order.getRiderId() == null) {
            evidence.add("No rider is assigned to the order");
            if (order.getStatus() == Order.OrderStatus.READY) {
                if (dispatchJob == null) {
                    return "DISPATCH_JOB_MISSING";
                }
                if (dispatchJob.getStatus() == DispatchJobStatus.QUEUED) {
                    return "DISPATCH_QUEUED";
                }
                if (dispatchJob.getStatus() == DispatchJobStatus.OFFERED) {
                    return "RIDER_OFFER_PENDING";
                }
                if (dispatchJob.getStatus() == DispatchJobStatus.CANCELLED) {
                    return "DISPATCH_CANCELLED";
                }
            }
            return "WAITING_FOR_RIDER_ASSIGNMENT";
        }

        RiderLocationSnapshot location = tracking.riderLocation();
        if (location == null || !location.online()) {
            evidence.add("Assigned rider has no location ping within the last 60 seconds");
            return "RIDER_LOCATION_STALE";
        }
        evidence.add("Assigned rider location last updated at: " + location.updatedAt());
        return order.getStatus() == Order.OrderStatus.PICKED_UP
            ? "RIDER_DELIVERY_IN_PROGRESS"
            : "RIDER_ASSIGNED";
    }

    private String whereAnswer(Order order, OrderTrackingSnapshot tracking) {
        RiderLocationSnapshot location = tracking.riderLocation();
        if (location != null && location.online()) {
            String eta = tracking.etaMinutes() == null
                ? "An ETA is not available yet."
                : "The current estimated travel time is about "
                    + tracking.etaMinutes() + " minutes.";
            return "Your order status is " + order.getStatus() + ". The latest rider "
                + "location is latitude " + location.lat() + ", longitude "
                + location.lng() + ", updated at " + location.updatedAt() + ". " + eta;
        }
        if (order.getRiderId() != null) {
            if (location == null) {
                return "Your order status is " + order.getStatus()
                    + ". A rider is assigned, but no rider location has been recorded, "
                    + "so a current location and ETA are unavailable.";
            }
            return "Your order status is " + order.getStatus()
                + ". A rider is assigned, but their location ping is over 60 seconds old, "
                + "so a current location and ETA are unavailable.";
        }
        return "Your order status is " + order.getStatus()
            + ". No rider is currently assigned, so a rider location and ETA are unavailable.";
    }

    private boolean asksWhere(String question) {
        return question.contains("where") || question.contains("location")
            || question.contains("track");
    }

    private boolean asksWhyLate(String question) {
        return question.contains("why") || question.contains("late")
            || question.contains("delay");
    }
}
