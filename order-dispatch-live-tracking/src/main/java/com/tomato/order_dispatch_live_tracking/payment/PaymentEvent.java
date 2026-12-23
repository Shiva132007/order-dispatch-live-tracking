package com.tomato.order_dispatch_live_tracking.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "payment_events")
public class PaymentEvent {
    @Id
    @Column(name = "event_id", length = 200)
    private String id;

    @Column(nullable = false, length = 64)
    private String type;

    @Column(name = "order_id", nullable = false)
    private UUID orderId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "processed_at", nullable = false, updatable = false)
    private Instant processedAt;

    protected PaymentEvent() {
    }

    public PaymentEvent(String id, String type, UUID orderId, BigDecimal amount) {
        this.id = id;
        this.type = type;
        this.orderId = orderId;
        this.amount = amount;
    }

    @PrePersist
    protected void onCreate() {
        if (processedAt == null) {
            processedAt = Instant.now();
        }
    }

    public String getId() {
        return id;
    }

    public String getType() {
        return type;
    }

    public UUID getOrderId() {
        return orderId;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
