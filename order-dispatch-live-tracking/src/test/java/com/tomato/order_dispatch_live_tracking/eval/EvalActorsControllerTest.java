package com.tomato.order_dispatch_live_tracking.eval;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomato.order_dispatch_live_tracking.SecurityConfig;
import com.tomato.order_dispatch_live_tracking.auth.JwtTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = EvalActorsController.class)
@Import({SecurityConfig.class, JwtTokenService.class})
@TestPropertySource(properties = {
    "app.eval.actors.enabled=true",
    "app.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class EvalActorsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void createsActorsWithExpectedResponseFields() throws Exception {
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
            .andExpect(status().isBadRequest());
    }
}
