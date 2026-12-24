package com.tomato.order_dispatch_live_tracking.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class AuthServiceTest {
    private final ActorRepository actorRepository =
        org.mockito.Mockito.mock(ActorRepository.class);
    private final PasswordEncoder passwordEncoder =
        org.mockito.Mockito.mock(PasswordEncoder.class);
    private final JwtTokenService jwtTokenService =
        org.mockito.Mockito.mock(JwtTokenService.class);
    private final AuthService authService =
        new AuthService(actorRepository, passwordEncoder, jwtTokenService);

    @Test
    void registrationNormalizesEmailHashesPasswordAndReturnsRoleToken() {
        UUID id = UUID.randomUUID();
        when(actorRepository.existsByEmail("alex@example.com")).thenReturn(false);
        when(passwordEncoder.encode("secure-pass-123")).thenReturn("bcrypt-hash");
        when(actorRepository.saveAndFlush(any(Actor.class))).thenAnswer(invocation -> {
            Actor actor = invocation.getArgument(0);
            ReflectionTestUtils.setField(actor, "id", id);
            return actor;
        });
        when(jwtTokenService.issueToken(id, ActorRole.CUSTOMER)).thenReturn("signed-token");

        AuthResponse response = authService.register(new RegisterRequest(
            "Alex Customer",
            " Alex@Example.com ",
            "secure-pass-123",
            ActorRole.CUSTOMER,
            new BigDecimal("37.7749"),
            new BigDecimal("-122.4194")
        ));

        assertEquals(id, response.id());
        assertEquals("alex@example.com", response.email());
        assertEquals(ActorRole.CUSTOMER, response.role());
        assertEquals("signed-token", response.token());
        verify(actorRepository).saveAndFlush(org.mockito.ArgumentMatchers.argThat(
            actor -> actor.getPasswordHash().equals("bcrypt-hash")
                && actor.getEmail().equals("alex@example.com")
        ));
    }

    @Test
    void loginRejectsCredentialsForTheWrongRole() {
        Actor actor = new Actor(
            ActorRole.CUSTOMER,
            null,
            null,
            null,
            "Alex",
            "alex@example.com",
            "password-hash"
        );
        when(actorRepository.findByEmail("alex@example.com"))
            .thenReturn(Optional.of(actor));

        ResponseStatusException exception = assertThrows(
            ResponseStatusException.class,
            () -> authService.login(new LoginRequest(
                "alex@example.com",
                "secure-pass-123",
                ActorRole.RIDER
            ))
        );

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
    }

    @Test
    void loginReturnsTokenWhenPasswordAndRoleMatch() {
        UUID id = UUID.randomUUID();
        Actor actor = new Actor(
            ActorRole.RESTAURANT,
            null,
            null,
            null,
            "Tomato Kitchen",
            "shop@example.com",
            "bcrypt-hash"
        );
        ReflectionTestUtils.setField(actor, "id", id);
        when(actorRepository.findByEmail("shop@example.com"))
            .thenReturn(Optional.of(actor));
        when(passwordEncoder.matches("secure-pass-123", "bcrypt-hash"))
            .thenReturn(true);
        when(jwtTokenService.issueToken(id, ActorRole.RESTAURANT))
            .thenReturn("restaurant-token");

        AuthResponse response = authService.login(new LoginRequest(
            "SHOP@example.com",
            "secure-pass-123",
            ActorRole.RESTAURANT
        ));

        assertEquals(id, response.id());
        assertEquals(ActorRole.RESTAURANT, response.role());
        assertEquals("restaurant-token", response.token());
    }

    @Test
    void riderRegistrationRequiresStartingCoordinates() {
        ResponseStatusException exception = assertThrows(
            ResponseStatusException.class,
            () -> authService.register(new RegisterRequest(
                "Riley Rider",
                "riley@example.com",
                "secure-pass-123",
                ActorRole.RIDER,
                null,
                null
            ))
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }
}
