package com.tomato.order_dispatch_live_tracking.support;

import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/support")
@SecurityRequirement(name = "bearerAuth")
public class SupportController {
    private final SupportService supportService;

    public SupportController(SupportService supportService) {
        this.supportService = supportService;
    }

    @PostMapping("/ask")
    public SupportAskResponse ask(
        @Valid @RequestBody SupportAskRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        String role = jwt.getClaimAsStringList("roles").stream()
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "JWT must contain an actor role"
            ));
        if (!ActorRole.CUSTOMER.name().equals(role)) {
            throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Order support is available to customers only"
            );
        }
        return supportService.ask(UUID.fromString(jwt.getSubject()), request);
    }
}
