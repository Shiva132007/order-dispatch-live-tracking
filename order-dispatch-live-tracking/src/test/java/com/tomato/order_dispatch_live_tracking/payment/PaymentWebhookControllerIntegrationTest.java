package com.tomato.order_dispatch_live_tracking.payment;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.order.Order;
import com.tomato.order_dispatch_live_tracking.order.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "app.payment.webhook-secret=whsec_aiopen_r2_test")
@AutoConfigureMockMvc
class PaymentWebhookControllerIntegrationTest {
    private static final String SECRET = "whsec_aiopen_r2_test";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ActorRepository actorRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void signedWebhookProcessesOrderAndReplayIsIdempotent() throws Exception {
        Fixture fixture = createFixture();
        String eventId = "evt_" + UUID.randomUUID();
        String body = "{\"id\":\"" + eventId + "\","
            + "\"type\":\"payment.succeeded\",\"data\":{\"order_id\":\""
            + fixture.orderId() + "\",\"amount\":\"12.50\"}}";
        String signature = signatureHeader(body);
        try {
            mockMvc.perform(post("/api/payments/webhook")
                    .header("X-Signature", signature)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processed").value(true))
                .andExpect(jsonPath("$.duplicate").value(false));

            mockMvc.perform(post("/api/payments/webhook")
                    .header("X-Signature", signature)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processed").value(true))
                .andExpect(jsonPath("$.duplicate").value(true));

            Order paidOrder = transactionTemplate().execute(status ->
                orderRepository.findById(fixture.orderId()).orElseThrow()
            );
            if (paidOrder == null) {
                throw new AssertionError("Paid order was not persisted");
            }
            org.assertj.core.api.Assertions.assertThat(paidOrder.getPaymentStatus())
                .isEqualTo(PaymentStatus.SUCCEEDED);
            org.assertj.core.api.Assertions.assertThat(paidOrder.getStatus())
                .isEqualTo(Order.OrderStatus.ACCEPTED);
            org.assertj.core.api.Assertions.assertThat(
                jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM payment_events WHERE event_id = ?",
                    Integer.class,
                    eventId
                )
            ).isEqualTo(1);
        } finally {
            transactionTemplate().executeWithoutResult(status -> {
                jdbcTemplate.update("DELETE FROM payment_events WHERE event_id = ?", eventId);
                jdbcTemplate.update("DELETE FROM orders WHERE id = ?", fixture.orderId());
                jdbcTemplate.update("DELETE FROM actors WHERE id IN (?, ?)",
                    fixture.customerId(), fixture.restaurantId());
            });
        }
    }

    private Fixture createFixture() {
        return transactionTemplate().execute(status -> {
            Actor customer = actor(ActorRole.CUSTOMER);
            Actor restaurant = actor(ActorRole.RESTAURANT);
            actorRepository.saveAndFlush(customer);
            actorRepository.saveAndFlush(restaurant);

            Order order;
            try {
                var constructor = Order.class.getDeclaredConstructor();
                constructor.setAccessible(true);
                order = constructor.newInstance();
            } catch (ReflectiveOperationException exception) {
                throw new AssertionError(exception);
            }
            order.setCustomerId(customer.getId());
            order.setRestaurantId(restaurant.getId());
            order.setTotal(new BigDecimal("12.50"));
            order.setIdempotencyKey(UUID.randomUUID().toString());
            orderRepository.saveAndFlush(order);
            return new Fixture(customer.getId(), restaurant.getId(), order.getId());
        });
    }

    private Actor actor(ActorRole role) {
        return new Actor(role, null, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private String signatureHeader(String body) throws Exception {
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] digest = mac.doFinal(
            (timestamp + "." + body).getBytes(StandardCharsets.UTF_8)
        );
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(digest);
    }

    private TransactionTemplate transactionTemplate() {
        return new TransactionTemplate(transactionManager);
    }

    private record Fixture(UUID customerId, UUID restaurantId, UUID orderId) {
    }
}
