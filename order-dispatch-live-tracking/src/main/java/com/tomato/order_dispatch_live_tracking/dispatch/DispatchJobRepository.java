package com.tomato.order_dispatch_live_tracking.dispatch;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DispatchJobRepository extends JpaRepository<DispatchJob, UUID> {
    Optional<DispatchJob> findByOrderId(UUID orderId);

    @Query(value = """
        SELECT order_id
        FROM dispatch_jobs
        WHERE status = 'QUEUED' AND next_attempt_at <= :now
        ORDER BY created_at, order_id
        LIMIT 1
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    Optional<UUID> lockNextDueJob(@Param("now") Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from DispatchJob job where job.orderId = :orderId")
    Optional<DispatchJob> findByOrderIdForUpdate(@Param("orderId") UUID orderId);
}
