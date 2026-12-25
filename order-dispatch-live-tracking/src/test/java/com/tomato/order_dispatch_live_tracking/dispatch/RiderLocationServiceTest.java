package com.tomato.order_dispatch_live_tracking.dispatch;

import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import org.junit.jupiter.api.Test;

class RiderLocationServiceTest {
    @Test
    void updatesLocationWithOneDirectRoleScopedWrite() {
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        UUID riderId = UUID.randomUUID();
        BigDecimal latitude = new BigDecimal("37.774900");
        BigDecimal longitude = new BigDecimal("-122.419400");
        when(actorRepository.updateLocation(
            eq(riderId),
            eq(ActorRole.RIDER),
            eq(latitude),
            eq(longitude),
            org.mockito.ArgumentMatchers.any(Instant.class)
        )).thenReturn(1);

        new RiderLocationService(actorRepository).updateLocation(
            riderId,
            riderId,
            new RiderLocationRequest(latitude, longitude)
        );

        verify(actorRepository).updateLocation(
            eq(riderId),
            eq(ActorRole.RIDER),
            eq(latitude),
            eq(longitude),
            org.mockito.ArgumentMatchers.any(Instant.class)
        );
        verify(actorRepository, never()).findByIdForUpdate(riderId);
    }
}
