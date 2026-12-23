package com.tomato.order_dispatch_live_tracking.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.payment.PaymentStatus;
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

    @Column(name = "rider_id")
    private UUID riderId;

    @NotNull
    @DecimalMin("0.01")
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal total;

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status = OrderStatus.PLACED;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 16)
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;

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

    public UUID getRiderId() {
        return riderId;
    }

    public void assignRider(UUID riderId) {
        if (this.riderId != null) {
            throw new IllegalStateException("A rider is already assigned");
        }
        this.riderId = riderId;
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

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public void markPaymentSucceeded() {
        if (paymentStatus == PaymentStatus.SUCCEEDED) {
            return;
        }
        if (paymentStatus != PaymentStatus.PENDING || status != OrderStatus.PLACED) {
            throw new IllegalStateException("Order cannot be paid in its current state");
        }
        paymentStatus = PaymentStatus.SUCCEEDED;
        transitionTo(OrderStatus.ACCEPTED);
    }

    public void transitionTo(OrderStatus target) {
        if (target == status) {
            return;
        }

        boolean allowed = switch (status) {
            case PLACED -> target == OrderStatus.CANCELLED
                || (target == OrderStatus.ACCEPTED
                    && paymentStatus == PaymentStatus.SUCCEEDED);
            case ACCEPTED -> target == OrderStatus.READY || target == OrderStatus.CANCELLED;
            case READY -> target == OrderStatus.PICKED_UP || target == OrderStatus.CANCELLED;
            case PICKED_UP -> target == OrderStatus.DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
        if (!allowed) {
            throw new IllegalStateException(
                "Illegal order status transition: " + status + " -> " + target
            );
        }
        status = target;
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
