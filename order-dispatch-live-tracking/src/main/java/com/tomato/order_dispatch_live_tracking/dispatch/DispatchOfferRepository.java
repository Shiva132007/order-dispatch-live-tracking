package com.tomato.order_dispatch_live_tracking.dispatch;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DispatchOfferRepository extends JpaRepository<DispatchOffer, UUID> {
    List<DispatchOffer> findByRiderIdAndStatusAndExpiresAtAfterOrderByCreatedAtAsc(
        UUID riderId,
        DispatchOfferStatus status,
        Instant now
    );

    List<DispatchOffer> findTop100ByStatusAndExpiresAtLessThanEqualOrderByExpiresAtAsc(
        DispatchOfferStatus status,
        Instant now
    );

    List<DispatchOffer> findByOrderId(UUID orderId);

    long countByRiderIdAndStatusAndExpiresAtAfter(
        UUID riderId,
        DispatchOfferStatus status,
        Instant now
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select offer from DispatchOffer offer where offer.id = :id")
    Optional<DispatchOffer> findByIdForUpdate(@Param("id") UUID id);
}
