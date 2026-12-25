package com.tomato.order_dispatch_live_tracking.api;

import java.time.Instant;
import java.util.Objects;
import java.util.stream.Collectors;

import com.tomato.order_dispatch_live_tracking.actor.ActorNotFoundException;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchAccessDeniedException;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchConflictException;
import com.tomato.order_dispatch_live_tracking.dispatch.DispatchOfferNotFoundException;
import com.tomato.order_dispatch_live_tracking.order.OrderAccessDeniedException;
import com.tomato.order_dispatch_live_tracking.order.IdempotencyConflictException;
import com.tomato.order_dispatch_live_tracking.order.OrderNotFoundException;
import com.tomato.order_dispatch_live_tracking.order.OrderStateConflictException;
import com.tomato.order_dispatch_live_tracking.payment.InvalidPaymentWebhookException;
import com.tomato.order_dispatch_live_tracking.payment.PaymentConflictException;
import com.tomato.order_dispatch_live_tracking.payment.PaymentWebhookSecretNotConfiguredException;
import com.tomato.order_dispatch_live_tracking.payment.WebhookSignatureException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleRateLimitExceeded(
        RateLimitExceededException exception,
        HttpServletRequest request
    ) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
            .header("Retry-After", Long.toString(exception.getRetryAfterSeconds()))
            .body(error(HttpStatus.TOO_MANY_REQUESTS, exception.getMessage(), request).getBody());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatus(
        ResponseStatusException exception,
        HttpServletRequest request
    ) {
        return error(
            exception.getStatusCode(),
            Objects.requireNonNullElse(
                exception.getReason(),
                exception.getStatusCode().toString()
            ),
            request
        );
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleIdempotencyConflict(
        IdempotencyConflictException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.CONFLICT, exception.getMessage(), request);
    }

    @ExceptionHandler(ActorNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleActorNotFound(
        ActorNotFoundException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.NOT_FOUND, exception.getMessage(), request);
    }

    @ExceptionHandler(OrderNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleOrderNotFound(
        OrderNotFoundException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.NOT_FOUND, exception.getMessage(), request);
    }

    @ExceptionHandler({
        OrderStateConflictException.class,
        PaymentConflictException.class,
        DispatchConflictException.class
    })
    public ResponseEntity<ApiErrorResponse> handleStateConflict(
        RuntimeException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.CONFLICT, exception.getMessage(), request);
    }

    @ExceptionHandler(OrderAccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleOrderAccessDenied(
        OrderAccessDeniedException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.FORBIDDEN, exception.getMessage(), request);
    }

    @ExceptionHandler(DispatchAccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleDispatchAccessDenied(
        DispatchAccessDeniedException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.FORBIDDEN, exception.getMessage(), request);
    }

    @ExceptionHandler(DispatchOfferNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleDispatchOfferNotFound(
        DispatchOfferNotFoundException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.NOT_FOUND, exception.getMessage(), request);
    }

    @ExceptionHandler({WebhookSignatureException.class, PaymentWebhookSecretNotConfiguredException.class})
    public ResponseEntity<ApiErrorResponse> handleWebhookAuthentication(
        RuntimeException exception,
        HttpServletRequest request
    ) {
        HttpStatus status = exception instanceof WebhookSignatureException
            ? HttpStatus.UNAUTHORIZED
            : HttpStatus.SERVICE_UNAVAILABLE;
        return error(status, exception.getMessage(), request);
    }

    @ExceptionHandler(InvalidPaymentWebhookException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidPaymentWebhook(
        InvalidPaymentWebhookException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.BAD_REQUEST, exception.getMessage(), request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataConflict(
        DataIntegrityViolationException exception,
        HttpServletRequest request
    ) {
        return error(
            HttpStatus.CONFLICT,
            "The request conflicts with existing data",
            request
        );
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
        MethodArgumentNotValidException exception,
        HttpServletRequest request
    ) {
        String message = exception.getBindingResult().getFieldErrors().stream()
            .map(fieldError -> fieldError.getField() + " "
                + Objects.requireNonNullElse(fieldError.getDefaultMessage(), "is invalid"))
            .sorted()
            .collect(Collectors.joining("; "));
        return error(HttpStatus.BAD_REQUEST, message, request);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(
        ConstraintViolationException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.BAD_REQUEST, exception.getMessage(), request);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableBody(
        HttpMessageNotReadableException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.BAD_REQUEST, "Request body is invalid", request);
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiErrorResponse> handleMissingHeader(
        MissingRequestHeaderException exception,
        HttpServletRequest request
    ) {
        return error(
            HttpStatus.BAD_REQUEST,
            "Required header '" + exception.getHeaderName() + "' is missing",
            request
        );
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(
        MethodArgumentTypeMismatchException exception,
        HttpServletRequest request
    ) {
        return error(
            HttpStatus.BAD_REQUEST,
            "Invalid value for '" + exception.getName() + "'",
            request
        );
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(
        NoResourceFoundException exception,
        HttpServletRequest request
    ) {
        return error(HttpStatus.NOT_FOUND, "Endpoint or resource not found", request);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodNotAllowed(
        HttpRequestMethodNotSupportedException exception,
        HttpServletRequest request
    ) {
        return error(
            HttpStatus.METHOD_NOT_ALLOWED,
            "HTTP method is not supported for this endpoint",
            request
        );
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleUnsupportedMediaType(
        HttpMediaTypeNotSupportedException exception,
        HttpServletRequest request
    ) {
        return error(
            HttpStatus.UNSUPPORTED_MEDIA_TYPE,
            "Content-Type is not supported",
            request
        );
    }

    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ApiErrorResponse> handleNotAcceptable(
        HttpMediaTypeNotAcceptableException exception,
        HttpServletRequest request
    ) {
        return error(
            HttpStatus.NOT_ACCEPTABLE,
            "Requested response type is not available",
            request
        );
    }

    private ResponseEntity<ApiErrorResponse> error(
        HttpStatusCode status,
        String message,
        HttpServletRequest request
    ) {
        HttpStatus httpStatus = HttpStatus.valueOf(status.value());
        return ResponseEntity.status(status).body(new ApiErrorResponse(
            Instant.now().toString(),
            status.value(),
            httpStatus.getReasonPhrase(),
            message,
            request.getRequestURI()
        ));
    }
}
