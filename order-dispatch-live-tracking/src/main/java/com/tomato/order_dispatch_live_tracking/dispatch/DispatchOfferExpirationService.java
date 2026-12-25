package com.tomato.order_dispatch_live_tracking.dispatch;

import java.time.Instant;
import java.util.List;

import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DispatchOfferExpirationService {
    private final OrderRepository orderRepository;
    private final DispatchJobRepository jobRepository;
    private final DispatchOfferRepository offerRepository;

    public DispatchOfferExpirationService(
        OrderRepository orderRepository,
        DispatchJobRepository jobRepository,
        DispatchOfferRepository offerRepository
    ) {
        this.orderRepository = orderRepository;
        this.jobRepository = jobRepository;
        this.offerRepository = offerRepository;
    }

    @Transactional
    public void expireDueOffers() {
        Instant now = Instant.now();
        List<DispatchOffer> expiredOffers = offerRepository
            .findTop100ByStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
                DispatchOfferStatus.PENDING,
                now
            );
        for (DispatchOffer candidate : expiredOffers) {
            DispatchJob job = jobRepository.findByOrderIdForUpdate(candidate.getOrderId())
                .orElse(null);
            Order order = orderRepository.findByIdForUpdate(candidate.getOrderId())
                .orElse(null);
            DispatchOffer offer = offerRepository.findByIdForUpdate(candidate.getId())
                .orElse(null);
            if (order == null || offer == null
                || offer.getStatus() != DispatchOfferStatus.PENDING
                || offer.getExpiresAt().isAfter(now)) {
                continue;
            }
            offer.expire();
            if (job != null) {
                if (order.getStatus() == Order.OrderStatus.READY
                    && order.getRiderId() == null) {
                    job.retryAt(now);
                } else {
                    job.cancel();
                }
            }
        }
    }
}
