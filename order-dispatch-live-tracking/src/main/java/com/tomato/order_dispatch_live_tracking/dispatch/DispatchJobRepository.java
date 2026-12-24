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

public interface DispatchJobRepository extends JpaRepository<DispatchJob, UUID> {
    Optional<DispatchJob> findByOrderId(UUID orderId);

    @Query("""
        select job.orderId from DispatchJob job
        where job.status = :status and job.nextAttemptAt <= :now
        order by job.createdAt
        """)
    List<UUID> findDueJobs(
        @Param("status") DispatchJobStatus status,
        @Param("now") Instant now,
        org.springframework.data.domain.Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from DispatchJob job where job.orderId = :orderId")
    Optional<DispatchJob> findByOrderIdForUpdate(@Param("orderId") UUID orderId);
}
