package com.tomato.order_dispatch_live_tracking.dispatch;

import java.time.Instant;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.ActorNotFoundException;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RiderLocationService {
    private final ActorRepository actorRepository;

    public RiderLocationService(ActorRepository actorRepository) {
        this.actorRepository = actorRepository;
    }

    @Transactional
    public void updateLocation(
        UUID riderId,
        UUID authenticatedRiderId,
        RiderLocationRequest location
    ) {
        if (!riderId.equals(authenticatedRiderId)) {
            throw new DispatchAccessDeniedException();
        }
        int updated = actorRepository.updateLocation(
            riderId,
            ActorRole.RIDER,
            location.lat(),
            location.lng(),
            Instant.now()
        );
        if (updated == 0) {
            throw new ActorNotFoundException("Rider");
        }
    }
}
