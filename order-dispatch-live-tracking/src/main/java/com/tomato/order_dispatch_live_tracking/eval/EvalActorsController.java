package com.tomato.order_dispatch_live_tracking.eval;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.auth.JwtTokenService;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/eval/actors")
@ConditionalOnProperty(
    name = "app.eval.actors.enabled",
    havingValue = "true"
)
public class EvalActorsController {
    private final JwtTokenService jwtTokenService;

    public EvalActorsController(JwtTokenService jwtTokenService) {
        this.jwtTokenService = jwtTokenService;
    }

    @PostMapping
    public EvalActorsResponse createActors(
        @Valid @RequestBody EvalActorsRequest request
    ) {
        List<EvalActorsResponse.Rider> riders = new ArrayList<>(request.riders());
        for (int i = 0; i < request.riders(); i++) {
            UUID id = UUID.randomUUID();
            riders.add(new EvalActorsResponse.Rider(
                id,
                jwtTokenService.issueToken(id, "RIDER"),
                request.riderCapacity()
            ));
        }

        List<EvalActorsResponse.Actor> restaurants =
            createActors(request.restaurants(), "RESTAURANT");
        List<EvalActorsResponse.Actor> customers =
            createActors(request.customers(), "CUSTOMER");

        return new EvalActorsResponse(riders, restaurants, customers);
    }

    private List<EvalActorsResponse.Actor> createActors(int count, String role) {
        List<EvalActorsResponse.Actor> actors = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            UUID id = UUID.randomUUID();
            actors.add(new EvalActorsResponse.Actor(
                id,
                jwtTokenService.issueToken(id, role)
            ));
        }
        return actors;
    }
}
