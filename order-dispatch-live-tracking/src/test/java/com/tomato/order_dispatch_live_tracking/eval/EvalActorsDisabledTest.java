package com.tomato.order_dispatch_live_tracking.eval;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.tomato.order_dispatch_live_tracking.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = EvalActorsController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
    "app.eval.actors.enabled=false",
    "app.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class EvalActorsDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void endpointIsNotRegisteredWhenFeatureFlagIsOff() throws Exception {
        mockMvc.perform(post("/api/eval/actors"))
            .andExpect(status().isNotFound());
    }
}
