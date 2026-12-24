package com.tomato.order_dispatch_live_tracking.dispatch;

import java.util.UUID;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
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

    public RiderController(
        RiderLocationService locationService,
        DispatchService dispatchService
    ) {
        this.locationService = locationService;
        this.dispatchService = dispatchService;
    }

    @PostMapping("/location")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Update the authenticated rider's latest location")
    public void updateLocation(
        @PathVariable UUID riderId,
        @Valid @RequestBody RiderLocationRequest request,
        @AuthenticationPrincipal Jwt jwt
    ) {
        locationService.updateLocation(
            riderId,
            UUID.fromString(jwt.getSubject()),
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
