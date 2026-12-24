package com.tomato.order_dispatch_live_tracking.eval;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EvalAccessKeyService {
    private final String expectedKey;
    private final boolean required;

    public EvalAccessKeyService(
        @Value("${app.eval.access-key:}") String expectedKey,
        @Value("${app.eval.access-key-required:false}") boolean required
    ) {
        this.expectedKey = expectedKey;
        this.required = required;
    }

    public void verify(String suppliedKey) {
        if (!required) {
            return;
        }
        if (expectedKey.isBlank()) {
            throw new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Demo access key is not configured"
            );
        }

        boolean matches = suppliedKey != null && MessageDigest.isEqual(
            expectedKey.getBytes(StandardCharsets.UTF_8),
            suppliedKey.getBytes(StandardCharsets.UTF_8)
        );
        if (!matches) {
            throw new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "A valid demo access key is required"
            );
        }
    }
}
