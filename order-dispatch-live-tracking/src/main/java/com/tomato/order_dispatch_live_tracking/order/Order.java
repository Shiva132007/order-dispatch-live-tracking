package com.tomato.order_dispatch_live_tracking.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

@Entity
@Table(
    name="orders",
    uniqueConstraints=@UniqueConstraint(
        columnNames={"customer_id","idempotency_key"}
    )
)
public class Order {
    @Id
    @GeneratedValue(strategy=GenerationType.UUID)
    private UUID id;

    @NotNull
    @Column(nullable=false)
    private UUID customerId;

    @NotNull
    @Column(nullable = false)
    private UUID restaurantId;

    @NotNull
    @DecimalMin("0.01")
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal total;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status = OrderStatus.PLACED;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @NotNull
    @Column(name="idempotency_key",nullable=false)
    private String idempotencyKey;

    protected Order(){

    }
    @PrePersist
    protected void onCreate(){
        if(createdAt == null){
            createdAt = Instant.now();
        }
    }

    public UUID getId(){
        return id;
    }

    public UUID getCustomerId(){
        return customerId;
    }

    public void setCustomerId(UUID customerId){
        this.customerId=customerId;
    }
    public UUID getRestaurantId(){
        return restaurantId;
    }

    public void setRestaurantId(UUID restaurantId){
        this.restaurantId = restaurantId;
    }

    public BigDecimal getTotal(){
        return total;
    }

    public void setTotal(BigDecimal total){
        this.total=total;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getIdempotencyKey(){
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey){
        this.idempotencyKey=idempotencyKey;
    }

    public enum OrderStatus {
        PLACED,
        ACCEPTED,
        READY,
        PICKED_UP,
        DELIVERED,
        CANCELLED
    }
}
