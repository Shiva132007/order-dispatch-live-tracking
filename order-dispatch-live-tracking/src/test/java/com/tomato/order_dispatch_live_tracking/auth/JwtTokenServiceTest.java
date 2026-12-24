package com.tomato.order_dispatch_live_tracking.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class JwtTokenServiceTest {

    @Test
    void issuesSignedTokenWithActorSubjectAndRole() {
        byte[] keyBytes = new byte[32];
        SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
        JwtEncoder encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        JwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
            .macAlgorithm(MacAlgorithm.HS256)
            .build();
        JwtTokenService tokenService = new JwtTokenService(encoder);
        UUID actorId = UUID.randomUUID();

        Jwt token = decoder.decode(tokenService.issueToken(actorId, ActorRole.CUSTOMER));

        assertEquals("https://tomato-live.local", token.getIssuer().toString());
        assertEquals(actorId.toString(), token.getSubject());
        assertEquals(List.of("CUSTOMER"), token.getClaimAsStringList("roles"));
        assertTrue(token.getExpiresAt().isAfter(token.getIssuedAt()));
    }
}
