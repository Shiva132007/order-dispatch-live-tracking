package com.tomato.order_dispatch_live_tracking.order;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
@RequestMapping("/api/orders")
@SecurityRequirement(name = "bearerAuth")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService){
        this.orderService=orderService;
    }

    @PostMapping
    @Operation(summary = "Create an order for the authenticated customer")
    @ApiResponse(responseCode = "201", description = "Order created or replayed")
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
    @Operation(summary = "Get an order belonging to the authenticated customer")
    public OrderResponse getOrder(
        @PathVariable UUID id,
        @AuthenticationPrincipal Jwt jwt
    ){
        UUID actorId = UUID.fromString(jwt.getSubject());
        ActorRole actorRole = actorRole(jwt);
        return orderService.getOrderForActor(id, actorId, actorRole)
            .orElseThrow(()-> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Order not Found"
            ));
    }

    @GetMapping
    public List<OrderResponse> getCustomerOrders(
        @AuthenticationPrincipal Jwt jwt
    ) {
        return orderService.listCustomerOrders(
            UUID.fromString(jwt.getSubject())
        );
    }

    @GetMapping("/restaurant")
    public List<OrderResponse> getRestaurantOrders(
        @AuthenticationPrincipal Jwt jwt
    ) {
        return orderService.listRestaurantOrders(
            UUID.fromString(jwt.getSubject())
        );
    }

    @GetMapping("/rider")
    public List<OrderResponse> getRiderOrders(
        @AuthenticationPrincipal Jwt jwt
    ) {
        return orderService.listRiderOrders(
            UUID.fromString(jwt.getSubject())
        );
    }

    @PostMapping("/{id}/status")
    @Operation(summary = "Move an owned order to a legal next status")
    public OrderResponse changeStatus(
        @PathVariable UUID id,
        @Valid @RequestBody OrderStatusRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        return orderService.transitionStatus(
            id,
            UUID.fromString(jwt.getSubject()),
            actorRole(jwt),
            request.status()
        );
    }

    private static ActorRole actorRole(Jwt jwt) {
        String roleClaim = jwt.getClaimAsStringList("roles").stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "JWT must contain an actor role"
            ));
        try {
            return ActorRole.valueOf(roleClaim);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "JWT actor role is not supported"
            );
        }
    }
}
