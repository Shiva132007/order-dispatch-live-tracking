package com.tomato.order_dispatch_live_tracking.dispatch;

import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.api.ApiRateLimitService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/riders/{riderId}")
@SecurityRequirement(name = "bearerAuth")
public class RiderController {
    private final RiderLocationService locationService;
    private final DispatchService dispatchService;
    private final ApiRateLimitService rateLimitService;
    private final int locationPingLimit;
    private final int rateLimitWindowSeconds;

    public RiderController(
        RiderLocationService locationService,
        DispatchService dispatchService,
        ApiRateLimitService rateLimitService,
        @Value("${app.rate-limit.location-ping-max:20}") int locationPingLimit,
        @Value("${app.rate-limit.window-seconds:60}") int rateLimitWindowSeconds
    ) {
        this.locationService = locationService;
        this.dispatchService = dispatchService;
        this.rateLimitService = rateLimitService;
        this.locationPingLimit = locationPingLimit;
        this.rateLimitWindowSeconds = rateLimitWindowSeconds;
    }

    @PostMapping("/location")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Update the authenticated rider's latest location")
    @ApiResponse(responseCode = "429", description = "Rate limit exceeded")
    public void updateLocation(
        @PathVariable UUID riderId,
        @Valid @RequestBody RiderLocationRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        UUID authenticatedRiderId = UUID.fromString(jwt.getSubject());
        rateLimitService.check(
            "rider-location",
            authenticatedRiderId,
            locationPingLimit,
            rateLimitWindowSeconds
        );
        locationService.updateLocation(
            riderId,
            authenticatedRiderId,
            request
        );
    }

    @GetMapping("/offers")
    @Operation(summary = "List unexpired dispatch offers for a rider")
    public RiderOffersResponse getOffers(
        @PathVariable UUID riderId,
        @AuthenticationPrincipal Jwt jwt
    ) {
        return dispatchService.getOffers(riderId, UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/offers/{offerId}/accept")
    @Operation(summary = "Accept an unexpired dispatch offer")
    public RiderOfferAcceptanceResponse acceptOffer(
        @PathVariable UUID riderId,
        @PathVariable UUID offerId,
        @AuthenticationPrincipal Jwt jwt
    ) {
        return dispatchService.acceptOffer(
            riderId,
            UUID.fromString(jwt.getSubject()),
            offerId
        );
    }
}
