package com.tomato.order_dispatch_live_tracking.auth;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
    private static final String INVALID_CREDENTIALS =
        "Email, password, or account type is incorrect";

    private final ActorRepository actorRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    public AuthService(
        ActorRepository actorRepository,
        PasswordEncoder passwordEncoder,
        JwtTokenService jwtTokenService
    ) {
        this.actorRepository = actorRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (request.role() == ActorRole.ADMIN) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Admin accounts cannot be created through public registration"
            );
        }
        if (passwordBytes(request.password()).length > 72) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Password must be no more than 72 UTF-8 bytes"
            );
        }
        if (request.latitude() == null || request.longitude() == null) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "All accounts require a starting latitude and longitude"
            );
        }

        String email = normalizeEmail(request.email());
        if (actorRepository.existsByEmail(email)) {
            throw emailAlreadyRegistered();
        }

        Actor actor = new Actor(
            request.role(),
            request.role() == ActorRole.RIDER ? 2 : null,
            request.latitude(),
            request.longitude(),
            request.displayName().trim(),
            email,
            passwordEncoder.encode(request.password())
        );
        try {
            return toResponse(actorRepository.saveAndFlush(actor));
        } catch (DataIntegrityViolationException exception) {
            throw emailAlreadyRegistered();
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        Actor actor = actorRepository.findByEmail(email)
            .filter(candidate -> candidate.getRole() == request.role())
            .filter(candidate -> candidate.getPasswordHash() != null)
            .filter(candidate ->
                passwordEncoder.matches(request.password(), candidate.getPasswordHash())
            )
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                INVALID_CREDENTIALS
            ));
        return toResponse(actor);
    }

    private AuthResponse toResponse(Actor actor) {
        return new AuthResponse(
            actor.getId(),
            actor.getDisplayName(),
            actor.getEmail(),
            actor.getRole(),
            jwtTokenService.issueToken(actor.getId(), actor.getRole())
        );
    }

    private static byte[] passwordBytes(String password) {
        return password.getBytes(StandardCharsets.UTF_8);
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static ResponseStatusException emailAlreadyRegistered() {
        return new ResponseStatusException(
            HttpStatus.CONFLICT,
            "An account with this email already exists"
        );
    }
}
