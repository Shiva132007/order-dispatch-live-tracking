package com.tomato.order_dispatch_live_tracking.payment;

import java.io.IOException;
import java.math.BigDecimal;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

@Service
public class PaymentWebhookService {
    private final PaymentWebhookSignatureVerifier signatureVerifier;
    private final PaymentProcessor paymentProcessor;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PaymentWebhookService(
        PaymentWebhookSignatureVerifier signatureVerifier,
        PaymentProcessor paymentProcessor
    ) {
        this.signatureVerifier = signatureVerifier;
        this.paymentProcessor = paymentProcessor;
    }

    public PaymentWebhookResponse receive(String signature, String rawBody) {
        signatureVerifier.verify(signature, rawBody);

        PaymentWebhookRequest event;
        try {
            event = objectMapper.readValue(rawBody, PaymentWebhookRequest.class);
        } catch (IOException exception) {
            throw new InvalidPaymentWebhookException("Webhook JSON body is invalid");
        }

        if (event.id() == null || event.id().isBlank()
            || event.id().length() > 200
            || event.data() == null
            || event.data().orderId() == null
            || event.data().amount() == null
            || event.data().amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidPaymentWebhookException("Required webhook fields are missing or invalid");
        }
        if (!"payment.succeeded".equals(event.type())) {
            throw new InvalidPaymentWebhookException("Unsupported payment webhook event type");
        }

        return paymentProcessor.process(event);
    }
}
