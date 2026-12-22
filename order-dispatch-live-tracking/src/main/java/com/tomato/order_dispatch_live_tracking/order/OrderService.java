package com.tomato.order_dispatch_live_tracking.order;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class OrderService {
    private final OrderRepository orderRepository;
    public OrderService(OrderRepository orderRepository){
        this.orderRepository=orderRepository;
    }

    public OrderResponse createOrder(
        UUID customerId,
        CreateOrderRequest request,
        String idempotencyKey
    ){
        Optional<Order> existingOrder =
            orderRepository.findByCustomerIdAndIdempotencyKey(
                customerId,
                idempotencyKey
                );
        if (existingOrder.isPresent()){
            return toResponse(existingOrder.get());
        }

        Order order = new Order();
        order.setCustomerId(customerId);
        order.setRestaurantId(request.restaurantId());
        order.setTotal(request.total());
        order.setIdempotencyKey(idempotencyKey);

        Order savedOrder = orderRepository.save(order);
        return toResponse(savedOrder);
    }

    public Optional<OrderResponse> getOrder(UUID orderId, UUID customerId){
        return orderRepository.findByIdAndCustomerId(orderId, customerId)
        .map(this::toResponse);
    }

    private OrderResponse toResponse(Order order){
        return new OrderResponse(
            order.getId(),
            order.getStatus(),
            order.getTotal()
        );
    }
}
