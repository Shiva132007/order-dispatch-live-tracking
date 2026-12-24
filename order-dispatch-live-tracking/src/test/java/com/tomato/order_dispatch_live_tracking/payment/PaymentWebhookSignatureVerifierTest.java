package com.tomato.order_dispatch_live_tracking.payment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;

class PaymentWebhookSignatureVerifierTest {
    private static final String SECRET = "whsec_aiopen_r2_test";

    @Test
    void acceptsValidSignatureForExactRawBody() throws Exception {
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String body = "{\"id\":\"evt_1\",\"type\":\"payment.succeeded\"}";
        String header = signatureHeader(timestamp, body);

        assertDoesNotThrow(() ->
            new PaymentWebhookSignatureVerifier(SECRET).verify(header, body)
        );
    }

    @Test
    void rejectsBodyChangedAfterSigning() throws Exception {
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String signedBody = "{\"id\":\"evt_1\"}";
        String changedBody = "{\"id\": \"evt_1\"}";
        String header = signatureHeader(timestamp, signedBody);

        assertThrows(
            WebhookSignatureException.class,
            () -> new PaymentWebhookSignatureVerifier(SECRET)
                .verify(header, changedBody)
        );
    }

    @Test
    void rejectsExpiredTimestampAndMissingSecret() throws Exception {
        String timestamp = Long.toString(Instant.now().minusSeconds(301).getEpochSecond());
        String body = "{}";
        String header = signatureHeader(timestamp, body);

        assertThrows(
            WebhookSignatureException.class,
            () -> new PaymentWebhookSignatureVerifier(SECRET).verify(header, body)
        );
        assertThrows(
            PaymentWebhookSecretNotConfiguredException.class,
            () -> new PaymentWebhookSignatureVerifier("").verify(header, body)
        );
    }

    private String signatureHeader(String timestamp, String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(
            SECRET.getBytes(StandardCharsets.UTF_8),
            "HmacSHA256"
        ));
        byte[] digest = mac.doFinal(
            (timestamp + "." + body).getBytes(StandardCharsets.UTF_8)
        );
        return "t=" + timestamp + ",v1=" + HexFormat.of().formatHex(digest);
    }
}
