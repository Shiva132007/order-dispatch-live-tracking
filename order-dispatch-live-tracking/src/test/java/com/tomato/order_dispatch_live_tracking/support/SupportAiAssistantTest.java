package com.tomato.order_dispatch_live_tracking.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class SupportAiAssistantTest {
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void callsGroundedToolsAndReturnsModelAnswer() throws Exception {
        UUID orderId = UUID.randomUUID();
        AtomicReference<String> continuationBody = new AtomicReference<>();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/responses", exchange -> {
            String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String response;
            if (request.contains("function_call_output")) {
                continuationBody.set(request);
                response = "{\"output_text\":\"The order is READY and a rider is being assigned.\"}";
            } else {
                response = "{\"output\":[{\"type\":\"function_call\","
                    + "\"call_id\":\"call_status\",\"name\":\"get_order_status\","
                    + "\"arguments\":\"{\\\"order_id\\\":\\\"" + orderId + "\\\"}\"},"
                    + "{\"type\":\"function_call\",\"call_id\":\"call_delay\","
                    + "\"name\":\"classify_delay\",\"arguments\":\"{\\\"order_id\\\":\\\""
                    + orderId + "\\\"}\"}]}";
            }
            byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();

        SupportAiAssistant assistant = assistant("test-key");
        SupportAskResponse facts = new SupportAskResponse(
            orderId,
            com.tomato.order_dispatch_live_tracking.order.Order.OrderStatus.READY,
            "The order is READY and no rider is assigned.",
            "DISPATCH_QUEUED",
            java.util.List.of("Stored order status: READY"),
            null
        );

        String answer = assistant.answer(
            "Where is my order?",
            facts
        );

        assertThat(answer).isEqualTo("The order is READY and a rider is being assigned.");
        assertThat(continuationBody.get()).contains("DISPATCH_QUEUED");
        assertThat(continuationBody.get()).contains("call_status");
        assertThat(continuationBody.get()).contains("call_delay");
    }

    @Test
    void usesGroundedFallbackWhenNoApiKeyIsConfigured() {
        SupportAiAssistant assistant = new SupportAiAssistant(
            "",
            "gpt-5-mini",
            URI.create("http://127.0.0.1/unused")
        );
        SupportAskResponse facts = new SupportAskResponse(
            UUID.randomUUID(),
            com.tomato.order_dispatch_live_tracking.order.Order.OrderStatus.PLACED,
            "Stored status is PLACED.",
            "PAYMENT_CONFIRMATION_PENDING",
            java.util.List.of(),
            null
        );

        assertThat(assistant.answer("Where is my order?", facts)).isNull();
    }

    private SupportAiAssistant assistant(String apiKey) throws IOException {
        return new SupportAiAssistant(
            apiKey,
            "gpt-5-mini",
            URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/responses")
        );
    }
}
