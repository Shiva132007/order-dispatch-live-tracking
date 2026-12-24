package com.tomato.order_dispatch_live_tracking.auth;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private ActorRepository actorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private String registeredEmail;

    @AfterEach
    void removeRegisteredTestAccount() {
        if (registeredEmail != null) {
            actorRepository.findByEmail(registeredEmail)
                .ifPresent(actor -> actorRepository.deleteById(actor.getId()));
        }
    }

    @Test
    void registeredCustomerCanSignInButCannotChooseAnotherRole() throws Exception {
        registeredEmail = UUID.randomUUID() + "@example.com";
        String password = "integration-test-password";
        String registration = jsonMapper.writeValueAsString(Map.of(
            "displayName", "Integration Customer",
            "email", registeredEmail,
            "password", password,
            "role", "CUSTOMER",
            "latitude", 12.9716,
            "longitude", 77.5946
        ));

        mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(registration))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.role").value("CUSTOMER"))
            .andExpect(jsonPath("$.token").isNotEmpty());

        Actor actor = actorRepository.findByEmail(registeredEmail).orElseThrow();
        assertNotEquals(password, actor.getPasswordHash());
        assertTrue(passwordEncoder.matches(password, actor.getPasswordHash()));

        String customerLogin = jsonMapper.writeValueAsString(Map.of(
            "email", registeredEmail,
            "password", password,
            "role", "CUSTOMER"
        ));
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(customerLogin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.role").value("CUSTOMER"))
            .andExpect(jsonPath("$.token").isNotEmpty());

        String wrongRoleLogin = jsonMapper.writeValueAsString(Map.of(
            "email", registeredEmail,
            "password", password,
            "role", "RIDER"
        ));
        mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(wrongRoleLogin))
            .andExpect(status().isUnauthorized());

        assertTrue(actor.getRole() == ActorRole.CUSTOMER);
    }
}
