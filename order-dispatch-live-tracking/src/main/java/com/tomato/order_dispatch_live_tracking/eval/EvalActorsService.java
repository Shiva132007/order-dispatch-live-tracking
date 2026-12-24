package com.tomato.order_dispatch_live_tracking.eval;

import java.util.ArrayList;
import java.util.List;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.auth.JwtTokenService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EvalActorsService {
    private final ActorRepository actorRepository;
    private final JwtTokenService jwtTokenService;

    public EvalActorsService(
        ActorRepository actorRepository,
        JwtTokenService jwtTokenService
    ) {
        this.actorRepository = actorRepository;
        this.jwtTokenService = jwtTokenService;
    }

    @Transactional
    public EvalActorsResponse createActors(EvalActorsRequest request) {
        List<Actor> riderActors = new ArrayList<>(request.riders());
        List<Actor> restaurantActors = new ArrayList<>(request.restaurants());
        List<Actor> customerActors = new ArrayList<>(request.customers());

        for (int i = 0; i < request.riders(); i++) {
            riderActors.add(new Actor(
                ActorRole.RIDER,
                request.riderCapacity(),
                request.near().lat(),
                request.near().lng()
            ));
        }
        for (int i = 0; i < request.restaurants(); i++) {
            restaurantActors.add(new Actor(
                ActorRole.RESTAURANT,
                null,
                request.near().lat(),
                request.near().lng()
            ));
        }
        for (int i = 0; i < request.customers(); i++) {
            customerActors.add(new Actor(
                ActorRole.CUSTOMER,
                null,
                request.near().lat(),
                request.near().lng()
            ));
        }

        List<Actor> savedRiders = actorRepository.saveAll(riderActors);
        List<Actor> savedRestaurants = actorRepository.saveAll(restaurantActors);
        List<Actor> savedCustomers = actorRepository.saveAll(customerActors);

        return new EvalActorsResponse(
            savedRiders.stream()
                .map(actor -> new EvalActorsResponse.Rider(
                    actor.getId(),
                    jwtTokenService.issueToken(actor.getId(), actor.getRole()),
                    actor.getCapacity()
                ))
                .toList(),
            savedRestaurants.stream()
                .map(actor -> toActorResponse(actor, ActorRole.RESTAURANT))
                .toList(),
            savedCustomers.stream()
                .map(actor -> toActorResponse(actor, ActorRole.CUSTOMER))
                .toList()
        );
    }

    private EvalActorsResponse.Actor toActorResponse(Actor actor, ActorRole role) {
        return new EvalActorsResponse.Actor(
            actor.getId(),
            jwtTokenService.issueToken(actor.getId(), role)
        );
    }
}
