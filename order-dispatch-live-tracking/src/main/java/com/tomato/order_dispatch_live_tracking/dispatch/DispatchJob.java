package com.tomato.order_dispatch_live_tracking.dispatch;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "dispatch_jobs")
public class DispatchJob {
    @Id
    @Column(name = "order_id")
    private UUID orderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DispatchJobStatus status = DispatchJobStatus.QUEUED;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DispatchJob() {
    }

    public DispatchJob(UUID orderId, Instant queuedAt) {
        this.orderId = orderId;
        this.nextAttemptAt = queuedAt;
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (nextAttemptAt == null) {
            nextAttemptAt = createdAt;
        }
    }

    public UUID getOrderId() {
        return orderId;
    }

    public DispatchJobStatus getStatus() {
        return status;
    }

    public void offerCreated() {
        status = DispatchJobStatus.OFFERED;
    }

    public void retryAt(Instant nextAttemptAt) {
        status = DispatchJobStatus.QUEUED;
        this.nextAttemptAt = nextAttemptAt;
    }

    public void assigned() {
        status = DispatchJobStatus.ASSIGNED;
    }

    public void cancel() {
        status = DispatchJobStatus.CANCELLED;
    }
}
