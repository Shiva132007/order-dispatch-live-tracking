package com.tomato.order_dispatch_live_tracking;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class SecurityConfigTest {

    @Test
    void mapsRolesClaimToSpringRoleAuthority() {
        Instant now = Instant.now();
        Jwt jwt = Jwt.withTokenValue("test-token")
            .header("alg", "HS256")
            .subject("actor-id")
            .issuedAt(now)
            .expiresAt(now.plusSeconds(60))
            .claim("roles", List.of("CUSTOMER"))
            .build();

        var authentication = new SecurityConfig()
            .jwtAuthenticationConverter()
            .convert(jwt);

        assertTrue(authentication.getAuthorities()
            .contains(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
    }

    @Test
    void acceptsCommaSeparatedFrontendOrigins() {
        var source = new SecurityConfig()
            .corsConfigurationSource(
                "https://frontend-shiva132007s-projects.vercel.app, "
                    + "https://frontend-git-main-shiva132007s-projects.vercel.app"
            );
        var request = new MockHttpServletRequest("GET", "/api/orders");
        var configuration = source.getCorsConfiguration(request);

        assertTrue(configuration != null);
        assertTrue(configuration.getAllowedOrigins().contains(
            "https://frontend-shiva132007s-projects.vercel.app"
        ));
        assertTrue(configuration.getAllowedOrigins().contains(
            "https://frontend-git-main-shiva132007s-projects.vercel.app"
        ));
    }
}
