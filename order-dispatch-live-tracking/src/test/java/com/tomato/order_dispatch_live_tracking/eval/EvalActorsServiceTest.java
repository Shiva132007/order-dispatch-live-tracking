package com.tomato.order_dispatch_live_tracking.eval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.auth.JwtTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class EvalActorsServiceTest {

    @Test
    void persistsActorsAndSeedsRidersAtRequestedLocation() {
        ActorRepository actorRepository = org.mockito.Mockito.mock(ActorRepository.class);
        List<List<Actor>> savedBatches = new ArrayList<>();
        when(actorRepository.saveAll(anyList())).thenAnswer(invocation -> {
            List<Actor> actors = invocation.getArgument(0);
            actors.forEach(actor ->
                ReflectionTestUtils.setField(actor, "id", UUID.randomUUID())
            );
            savedBatches.add(actors);
            return actors;
        });

        SecretKey key = new SecretKeySpec(new byte[32], "HmacSHA256");
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        EvalActorsService service = new EvalActorsService(
            actorRepository,
            new JwtTokenService(encoder)
        );
        BigDecimal latitude = new BigDecimal("37.774900");
        BigDecimal longitude = new BigDecimal("-122.419400");

        EvalActorsResponse response = service.createActors(new EvalActorsRequest(
            1,
            1,
            1,
            new EvalActorsRequest.Near(latitude, longitude),
            2
        ));

        assertEquals(1, response.riders().size());
        assertEquals(2, response.riders().get(0).capacity());
        assertEquals(1, response.restaurants().size());
        assertEquals(1, response.customers().size());
        assertEquals(3, savedBatches.size());
        assertEquals(ActorRole.RIDER, savedBatches.get(0).get(0).getRole());
        assertEquals(latitude, savedBatches.get(0).get(0).getLatitude());
        assertEquals(longitude, savedBatches.get(0).get(0).getLongitude());
        assertEquals(ActorRole.RESTAURANT, savedBatches.get(1).get(0).getRole());
        assertEquals(ActorRole.CUSTOMER, savedBatches.get(2).get(0).getRole());
    }
}
