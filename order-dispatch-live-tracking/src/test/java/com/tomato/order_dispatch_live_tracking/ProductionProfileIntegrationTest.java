package com.tomato.order_dispatch_live_tracking;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
    "DB_HOST=localhost",
    "DB_PORT=5432",
    "DB_NAME=tomato_live",
    "DB_USERNAME=postgres",
    "JWT_SECRET=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
    "PAYMENT_WEBHOOK_SECRET=production-profile-test-secret",
    "FRONTEND_ORIGIN=https://tomato-live.vercel.app",
    "PORT=8080"
})
@ActiveProfiles("prod")
@AutoConfigureMockMvc
class ProductionProfileIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Test
    void exposesSafeHealthProbeWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"))
            .andExpect(jsonPath("$.components").doesNotExist());
    }

    @Test
    void disablesPublicApiDocumentationAndEvaluationActors() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/eval/actors")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isNotFound());

        mockMvc.perform(post(
                "/api/eval/payments/" + java.util.UUID.randomUUID() + "/succeed"
            ))
            .andExpect(status().isNotFound());
    }

    @Test
    void allowsConfiguredFrontendToCallApiWithAuthorizationHeaders() throws Exception {
        mockMvc.perform(options("/api/eval/actors")
                .header("Origin", "https://tomato-live.vercel.app")
                .header("Access-Control-Request-Method", "POST")
                .header(
                    "Access-Control-Request-Headers",
                    "content-type,x-demo-access-key"
                ))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                .header().string(
                    "Access-Control-Allow-Origin",
                    "https://tomato-live.vercel.app"
                ));
    }
}
