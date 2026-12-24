package com.tomato.order_dispatch_live_tracking.eval;

import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping("/api/eval/actors")
@ConditionalOnProperty(
    name = "app.eval.actors.enabled",
    havingValue = "true"
)
public class EvalActorsController {
    private final EvalActorsService evalActorsService;
    private final EvalAccessKeyService evalAccessKeyService;

    public EvalActorsController(
        EvalActorsService evalActorsService,
        EvalAccessKeyService evalAccessKeyService
    ) {
        this.evalActorsService = evalActorsService;
        this.evalAccessKeyService = evalAccessKeyService;
    }

    @PostMapping
    @Operation(summary = "Create evaluation actors and return their JWTs")
    public EvalActorsResponse createActors(
        @Valid @RequestBody EvalActorsRequest request,
        @RequestHeader(value = "X-Demo-Access-Key", required = false)
        String accessKey
    ) {
        evalAccessKeyService.verify(accessKey);
        return evalActorsService.createActors(request);
    }
}
