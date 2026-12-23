package com.tomato.order_dispatch_live_tracking.order;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.List;

import com.tomato.order_dispatch_live_tracking.actor.ActorNotFoundException;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchJob;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchJobRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
    private final OrderRepository orderRepository;
    private final ActorRepository actorRepository;
    private final DispatchJobRepository dispatchJobRepository;

    public OrderService(
        OrderRepository orderRepository,
        ActorRepository actorRepository,
        DispatchJobRepository dispatchJobRepository
    ) {
        this.orderRepository=orderRepository;
        this.actorRepository = actorRepository;
        this.dispatchJobRepository = dispatchJobRepository;
    }

    public OrderResponse createOrder(
        UUID customerId,
        CreateOrderRequest request,
        String idempotencyKey
    ){
        if (!actorRepository.existsByIdAndRole(customerId, ActorRole.CUSTOMER)) {
            throw new ActorNotFoundException("Customer");
        }
        if (!actorRepository.existsByIdAndRole(
            request.restaurantId(),
            ActorRole.RESTAURANT
        )) {
            throw new ActorNotFoundException("Restaurant");
        }

        Optional<Order> existingOrder =
            orderRepository.findByCustomerIdAndIdempotencyKey(
                customerId,
                idempotencyKey
                );
        if (existingOrder.isPresent()){
            return existingOrConflict(existingOrder.get(), request);
        }

        Order order = new Order();
        order.setCustomerId(customerId);
        order.setRestaurantId(request.restaurantId());
        order.setTotal(request.total());
        order.setIdempotencyKey(idempotencyKey);

        try {
            return toResponse(orderRepository.saveAndFlush(order));
        } catch (DataIntegrityViolationException exception) {
            Order concurrentOrder = orderRepository
                .findByCustomerIdAndIdempotencyKey(customerId, idempotencyKey)
                .orElseThrow(() -> exception);
            return existingOrConflict(concurrentOrder, request);
        }
    }

    public Optional<OrderResponse> getOrder(UUID orderId, UUID customerId){
        return orderRepository.findByIdAndCustomerId(orderId, customerId)
        .map(this::toResponse);
    }

    public Optional<OrderResponse> getOrderForActor(
        UUID orderId,
        UUID actorId,
        ActorRole actorRole
    ) {
        return orderRepository.findById(orderId)
            .filter(order -> switch (actorRole) {
                case CUSTOMER -> actorId.equals(order.getCustomerId());
                case RESTAURANT -> actorId.equals(order.getRestaurantId());
                case RIDER -> actorId.equals(order.getRiderId());
                case ADMIN -> false;
            })
            .map(this::toResponse);
    }

    public List<OrderResponse> listCustomerOrders(UUID customerId) {
        return orderRepository.findByCustomerIdOrderByCreatedAtDesc(customerId)
            .stream()
            .map(this::toResponse)
            .toList();
    }

    public List<OrderResponse> listRestaurantOrders(UUID restaurantId) {
        return orderRepository.findByRestaurantIdOrderByCreatedAtDesc(restaurantId)
            .stream()
            .map(this::toResponse)
            .toList();
    }

    public List<OrderResponse> listRiderOrders(UUID riderId) {
        return orderRepository.findByRiderIdOrderByCreatedAtDesc(riderId)
            .stream()
            .map(this::toResponse)
            .toList();
    }

    @Transactional
    public OrderResponse transitionStatus(
        UUID orderId,
        UUID actorId,
        ActorRole actorRole,
        Order.OrderStatus targetStatus
    ) {
        Order order = orderRepository.findByIdForUpdate(orderId)
            .orElseThrow(() -> new OrderNotFoundException(orderId));

        boolean permitted = switch (actorRole) {
            case CUSTOMER -> actorId.equals(order.getCustomerId())
                && targetStatus == Order.OrderStatus.CANCELLED;
            case RESTAURANT -> actorId.equals(order.getRestaurantId())
                && (targetStatus == Order.OrderStatus.READY
                    || targetStatus == Order.OrderStatus.CANCELLED);
            case RIDER -> actorId.equals(order.getRiderId())
                && (targetStatus == Order.OrderStatus.PICKED_UP
                    || targetStatus == Order.OrderStatus.DELIVERED);
            case ADMIN -> targetStatus == Order.OrderStatus.CANCELLED;
        };
        if (!permitted) {
            throw new OrderAccessDeniedException();
        }

        Order.OrderStatus previousStatus = order.getStatus();
        try {
            order.transitionTo(targetStatus);
        } catch (IllegalStateException exception) {
            throw new OrderStateConflictException(exception.getMessage());
        }
        if (previousStatus != Order.OrderStatus.READY
            && targetStatus == Order.OrderStatus.READY) {
            dispatchJobRepository.save(new DispatchJob(order.getId(), Instant.now()));
        }
        return toResponse(order);
    }

    private OrderResponse toResponse(Order order){
        return new OrderResponse(
            order.getId(),
            order.getStatus(),
            order.getTotal()
        );
    }

    private OrderResponse existingOrConflict(
        Order existingOrder,
        CreateOrderRequest request
    ) {
        boolean sameRestaurant =
            existingOrder.getRestaurantId().equals(request.restaurantId());
        boolean sameTotal =
            existingOrder.getTotal().compareTo(request.total()) == 0;

        if (!sameRestaurant || !sameTotal) {
            throw new IdempotencyConflictException();
        }

        return toResponse(existingOrder);
    }
}
