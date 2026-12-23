package com.tomato.order_dispatch_live_tracking.payment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PaymentWebhookSignatureVerifier {
    private static final long MAX_CLOCK_SKEW_SECONDS = 300;

    private final String secret;

    public PaymentWebhookSignatureVerifier(
        @Value("${app.payment.webhook-secret:}") String secret
    ) {
        this.secret = secret;
    }

    public void verify(String signatureHeader, String rawBody) {
        if (secret.isBlank()) {
            throw new PaymentWebhookSecretNotConfiguredException();
        }
        if (signatureHeader == null || rawBody == null) {
            throw new WebhookSignatureException("Webhook signature is missing");
        }

        String timestamp = null;
        String signatureHex = null;
        for (String part : signatureHeader.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length != 2) {
                continue;
            }
            if (pair[0].equals("t")) {
                timestamp = pair[1];
            } else if (pair[0].equals("v1")) {
                signatureHex = pair[1];
            }
        }

        long signedAt;
        try {
            if (timestamp == null || signatureHex == null) {
                throw new NumberFormatException("Missing required signature parts");
            }
            signedAt = Long.parseLong(timestamp);
        } catch (NumberFormatException exception) {
            throw new WebhookSignatureException("Webhook signature header is malformed");
        }

        long now = System.currentTimeMillis() / 1000;
        if (signedAt < now - MAX_CLOCK_SKEW_SECONDS
            || signedAt > now + MAX_CLOCK_SKEW_SECONDS) {
            throw new WebhookSignatureException("Webhook signature timestamp is outside the allowed window");
        }

        byte[] providedSignature;
        try {
            providedSignature = HexFormat.of().parseHex(signatureHex);
        } catch (IllegalArgumentException exception) {
            throw new WebhookSignatureException("Webhook signature is not valid hexadecimal");
        }

        byte[] expectedSignature = calculateSignature(timestamp, rawBody);
        if (!MessageDigest.isEqual(expectedSignature, providedSignature)) {
            throw new WebhookSignatureException("Webhook signature does not match");
        }
    }

    private byte[] calculateSignature(String timestamp, String rawBody) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(
                secret.getBytes(StandardCharsets.UTF_8),
                "HmacSHA256"
            ));
            return mac.doFinal(
                (timestamp + "." + rawBody).getBytes(StandardCharsets.UTF_8)
            );
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("HMAC-SHA256 is unavailable", exception);
        }
    }
}
