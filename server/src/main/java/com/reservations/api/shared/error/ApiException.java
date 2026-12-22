package com.reservations.api.shared.error;

import org.springframework.http.HttpStatus;

import java.util.List;

public abstract class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final HttpStatus status;
    private final List<FieldViolation> errors;
    private final SuggestedSlot suggestedSlot;

    protected ApiException(ErrorCode errorCode, HttpStatus status, String message) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
        this.errors = List.of();
        this.suggestedSlot = null;
    }

    protected ApiException(ErrorCode errorCode, HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
        this.status = status;
        this.errors = List.of();
        this.suggestedSlot = null;
    }

    protected ApiException(
            ErrorCode errorCode,
            HttpStatus status,
            String message,
            List<FieldViolation> errors) {
        this(errorCode, status, message, errors, null);
    }

    protected ApiException(
            ErrorCode errorCode,
            HttpStatus status,
            String message,
            List<FieldViolation> errors,
            SuggestedSlot suggestedSlot) {
        super(message);
        this.errorCode = errorCode;
        this.status = status;
        this.errors = errors == null ? List.of() : List.copyOf(errors);
        this.suggestedSlot = suggestedSlot;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public List<FieldViolation> getErrors() {
        return errors;
    }

    public SuggestedSlot getSuggestedSlot() {
        return suggestedSlot;
    }
}
