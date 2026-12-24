package com.tomato.order_dispatch_live_tracking.eval;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.when;

import com.tomato.order_dispatch_live_tracking.SecurityConfig;
import com.tomato.order_dispatch_live_tracking.api.ApiExceptionHandler;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = EvalActorsController.class)
@Import({SecurityConfig.class, ApiExceptionHandler.class})
@TestPropertySource(properties = {
    "app.eval.actors.enabled=true",
    "app.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class EvalActorsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EvalActorsService evalActorsService;

    @MockitoBean
    private EvalAccessKeyService evalAccessKeyService;

    @Test
    void createsActorsWithExpectedResponseFields() throws Exception {
        UUID riderId = UUID.randomUUID();
        UUID restaurantId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        when(evalActorsService.createActors(
            org.mockito.ArgumentMatchers.any(EvalActorsRequest.class)
        )).thenReturn(new EvalActorsResponse(
            List.of(new EvalActorsResponse.Rider(riderId, "rider-token", 2)),
            List.of(new EvalActorsResponse.Actor(restaurantId, "restaurant-token")),
            List.of(new EvalActorsResponse.Actor(customerId, "customer-token"))
        ));

        mockMvc.perform(post("/api/eval/actors")
                .contentType("application/json")
                .content("""
                    {
                      "riders": 1,
                      "restaurants": 1,
                      "customers": 1,
                      "near": {"lat": 37.7749, "lng": -122.4194},
                      "rider_capacity": 2
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.riders[0].id").isNotEmpty())
            .andExpect(jsonPath("$.riders[0].token").isNotEmpty())
            .andExpect(jsonPath("$.riders[0].capacity").value(2))
            .andExpect(jsonPath("$.restaurants[0].id").isNotEmpty())
            .andExpect(jsonPath("$.restaurants[0].token").isNotEmpty())
            .andExpect(jsonPath("$.customers[0].id").isNotEmpty())
            .andExpect(jsonPath("$.customers[0].token").isNotEmpty());
    }

    @Test
    void rejectsNegativeActorCounts() throws Exception {
        mockMvc.perform(post("/api/eval/actors")
                .contentType("application/json")
                .content("""
                    {
                      "riders": -1,
                      "restaurants": 1,
                      "customers": 1,
                      "near": {"lat": 37.7749, "lng": -122.4194},
                      "rider_capacity": 2
                    }
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.error").value("Bad Request"))
            .andExpect(jsonPath("$.path").value("/api/eval/actors"));
    }

    @Test
    void unauthenticatedOrderRequestUsesStandardErrorShape() throws Exception {
        mockMvc.perform(get("/api/orders/" + UUID.randomUUID()))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.error").value("Unauthorized"))
            .andExpect(jsonPath("$.path").value(org.hamcrest.Matchers.startsWith("/api/orders/")));
    }
}
