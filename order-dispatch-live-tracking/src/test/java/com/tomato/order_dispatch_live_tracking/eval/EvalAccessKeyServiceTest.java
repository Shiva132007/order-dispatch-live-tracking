package com.tomato.order_dispatch_live_tracking.eval;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class EvalAccessKeyServiceTest {
    @Test
    void acceptsMatchingKeyAndRejectsMissingOrWrongKeys() {
        EvalAccessKeyService service = new EvalAccessKeyService("private-demo-key", true);

        assertDoesNotThrow(() -> service.verify("private-demo-key"));

        ResponseStatusException missingKey = assertThrows(
            ResponseStatusException.class,
            () -> service.verify(null)
        );
        assertEquals(401, missingKey.getStatusCode().value());

        ResponseStatusException wrongKey = assertThrows(
            ResponseStatusException.class,
            () -> service.verify("wrong-key")
        );
        assertEquals(401, wrongKey.getStatusCode().value());
    }

    @Test
    void failsClosedWhenARequiredKeyIsNotConfigured() {
        EvalAccessKeyService service = new EvalAccessKeyService("", true);

        ResponseStatusException exception = assertThrows(
            ResponseStatusException.class,
            () -> service.verify("any-key")
        );
        assertEquals(503, exception.getStatusCode().value());
    }

    @Test
    void leavesLocalEvaluationUnprotectedWhenKeyRequirementIsOff() {
        EvalAccessKeyService service = new EvalAccessKeyService("", false);

        assertDoesNotThrow(() -> service.verify(null));
    }
}
