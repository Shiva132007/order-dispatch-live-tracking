package com.tomato.order_dispatch_live_tracking.order;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;


public interface OrderRepository extends JpaRepository<Order, UUID> {
    Optional<Order> findByCustomerIdAndIdempotencyKey(
        UUID customerId,
        String idempotencyKey
    );

    Optional<Order> findByIdAndCustomerId(UUID id, UUID customerId);
}
