package com.tomato.order_dispatch_live_tracking.eval;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import com.tomato.order_dispatch_live_tracking.SecurityConfig;
import com.tomato.order_dispatch_live_tracking.api.ApiExceptionHandler;
import com.tomato.order_dispatch_live_tracking.payment.PaymentWebhookResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = EvalPaymentController.class)
@Import({SecurityConfig.class, ApiExceptionHandler.class})
@TestPropertySource(properties = {
    "app.eval.actors.enabled=true",
    "app.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
})
class EvalPaymentControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private EvalPaymentService evalPaymentService;

    @MockitoBean
    private EvalAccessKeyService evalAccessKeyService;

    @Test
    void simulatesPaymentWithoutRequiringAuthentication() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(evalPaymentService.simulateSuccess(orderId))
            .thenReturn(new PaymentWebhookResponse(true, false));

        mockMvc.perform(post("/api/eval/payments/" + orderId + "/succeed"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.processed").value(true))
            .andExpect(jsonPath("$.duplicate").value(false));

        verify(evalPaymentService).simulateSuccess(orderId);
    }
}
