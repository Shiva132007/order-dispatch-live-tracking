package com.tomato.order_dispatch_live_tracking.support;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** Optional Responses API function calling over order facts already loaded from the database. */
@Service
public class SupportAiAssistant {
    private static final Logger logger = LoggerFactory.getLogger(SupportAiAssistant.class);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String apiKey;
    private final String model;
    private final URI endpoint;

    public SupportAiAssistant(
        @Value("${app.support.openai.api-key:}") String apiKey,
        @Value("${app.support.openai.model:gpt-5-mini}") String model,
        @Value("${app.support.openai.endpoint:https://api.openai.com/v1/responses}") URI endpoint
    ) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.endpoint = endpoint;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(REQUEST_TIMEOUT)
            .build();
    }

    /** Returns null when AI is not configured or fails, allowing the grounded template fallback. */
    public String answer(String question, SupportAskResponse facts) {
        if (apiKey.isBlank()) {
            return null;
        }

        try {
            JsonNode firstResponse = send(firstRequest(question, facts.orderId()));
            JsonNode output = firstResponse.path("output");
            if (!output.isArray()) {
                return null;
            }

            List<JsonNode> toolCalls = new ArrayList<>();
            Set<String> calledTools = new HashSet<>();
            for (JsonNode item : output) {
                if ("function_call".equals(item.path("type").asText())) {
                    toolCalls.add(item);
                    calledTools.add(item.path("name").asText());
                }
            }
            if (!calledTools.containsAll(Set.of("get_order_status", "classify_delay"))) {
                return null;
            }

            List<JsonNode> continuation = new ArrayList<>();
            output.forEach(continuation::add);
            for (JsonNode call : toolCalls) {
                String toolOutput = runTool(call, facts);
                continuation.add(objectMapper.createObjectNode()
                    .put("type", "function_call_output")
                    .put("call_id", call.path("call_id").asText())
                    .put("output", toolOutput));
            }

            JsonNode finalResponse = send(objectMapper.createObjectNode()
                .put("model", model)
                .put("instructions", instructions())
                .set("input", objectMapper.valueToTree(continuation)));
            String text = outputText(finalResponse);
            return text == null || text.isBlank() ? null : text.trim();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            logger.warn("Order support AI call was interrupted; using grounded fallback");
            return null;
        } catch (IOException | RuntimeException exception) {
            logger.warn("Order support AI call failed; using grounded fallback: {}",
                exception.getMessage());
            return null;
        }
    }

    private JsonNode firstRequest(String question, UUID orderId) {
        var tools = objectMapper.createArrayNode();
        tools.add(tool("get_order_status", "Read the current persisted order status, rider location, and ETA."));
        tools.add(tool("classify_delay", "Read the operational delay classification and its evidence."));
        var input = objectMapper.createArrayNode();
        input.add(objectMapper.createObjectNode()
            .put("role", "user")
            .put("content", question + "\nOrder ID: " + orderId));

        ObjectNode request = objectMapper.createObjectNode()
            .put("model", model)
            .put("instructions", instructions())
            .put("tool_choice", "required");
        request.set("input", input);
        request.set("tools", tools);
        return request;
    }

    private JsonNode tool(String name, String description) {
        var properties = objectMapper.createObjectNode();
        properties.set("order_id", objectMapper.createObjectNode()
            .put("type", "string")
            .put("description", "The order UUID supplied by the customer"));
        var parameters = objectMapper.createObjectNode()
            .put("type", "object")
            .put("additionalProperties", false);
        parameters.set("properties", properties);
        parameters.set("required", objectMapper.createArrayNode().add("order_id"));

        var function = objectMapper.createObjectNode()
            .put("type", "function")
            .put("name", name)
            .put("description", description)
            .put("strict", true);
        function.set("parameters", parameters);
        return function;
    }

    private String runTool(JsonNode call, SupportAskResponse facts) throws IOException {
        String name = call.path("name").asText();
        JsonNode arguments = objectMapper.readTree(call.path("arguments").asText("{}"));
        UUID requestedOrderId = UUID.fromString(arguments.path("order_id").asText());
        if (!facts.orderId().equals(requestedOrderId)) {
            throw new IllegalArgumentException("Support tool requested a different order");
        }
        return switch (name) {
            case "get_order_status" -> objectMapper.writeValueAsString(objectMapper.createObjectNode()
                .put("order_id", facts.orderId().toString())
                .put("status", facts.status().name())
                .put("customer_answer", facts.answer())
                .put("eta_minutes", facts.etaMinutes()));
            case "classify_delay" -> objectMapper.writeValueAsString(objectMapper.createObjectNode()
                .put("order_id", facts.orderId().toString())
                .put("delay_reason", facts.delayReason())
                .set("evidence", objectMapper.valueToTree(facts.evidence())));
            default -> throw new IllegalArgumentException("Unknown support tool requested");
        };
    }

    private JsonNode send(JsonNode body) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(endpoint)
            .timeout(REQUEST_TIMEOUT)
            .header("Authorization", "Bearer " + apiKey)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
            .build();
        HttpResponse<String> response = httpClient.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("Responses API returned HTTP " + response.statusCode());
        }
        return objectMapper.readTree(response.body());
    }

    private String outputText(JsonNode response) {
        if (response.path("output_text").isTextual()) {
            return response.path("output_text").asText();
        }
        for (JsonNode item : response.path("output")) {
            if (!"message".equals(item.path("type").asText())) {
                continue;
            }
            for (JsonNode content : item.path("content")) {
                if ("output_text".equals(content.path("type").asText())) {
                    return content.path("text").asText();
                }
            }
        }
        return null;
    }

    private String instructions() {
        return "You are Tomato order support. Use both provided tools before answering. "
            + "Treat tool results as the only source of order status, location, ETA, and delay. "
            + "Do not infer or invent facts. If data is unavailable, say that clearly. "
            + "Answer the customer's question in at most three short sentences.";
    }
}
