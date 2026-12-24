package com.tomato.order_dispatch_live_tracking.restaurant;

import java.util.List;

import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/restaurants")
public class RestaurantController {
    private final ActorRepository actorRepository;

    public RestaurantController(ActorRepository actorRepository) {
        this.actorRepository = actorRepository;
    }

    @GetMapping
    public List<RestaurantResponse> listRestaurants() {
        return actorRepository
            .findByRoleAndEmailIsNotNullOrderByDisplayNameAsc(ActorRole.RESTAURANT)
            .stream()
            .map(actor -> new RestaurantResponse(
                actor.getId(),
                actor.getDisplayName()
            ))
            .toList();
    }
}
