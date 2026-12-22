package com.tomato.order_dispatch_live_tracking.order;

import java.net.URI;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService){
        this.orderService=orderService;
    }

    @PostMapping
    public ResponseEntity<OrderResponse> createOrder(
        @Valid @RequestBody CreateOrderRequest request,
        @RequestHeader("Idempotency-Key") String idempotencyKey,
        @AuthenticationPrincipal Jwt jwt
    ){
        if(idempotencyKey.isBlank()){
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Idempotency-Key must not be blank"
            );
        }

        UUID customerId = UUID.fromString(jwt.getSubject());
        OrderResponse response =
            orderService.createOrder(customerId, request, idempotencyKey);

        return ResponseEntity
            .created(URI.create("/api/orders/"+response.id()))
            .body(response);
    }

    @GetMapping("/{id}")
    public OrderResponse getOrder(
        @PathVariable UUID id,
        @AuthenticationPrincipal Jwt jwt
    ){
        UUID customerId = UUID.fromString(jwt.getSubject());
        return orderService.getOrder(id, customerId)
            .orElseThrow(()-> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Order not Found"
            ));
    }
}
