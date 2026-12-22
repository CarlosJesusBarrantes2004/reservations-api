package com.reservations.api.shared.error;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;
import java.util.List;

public record ApiError(
        Instant timestamp,
        int status,
        ErrorCode code,
        String message,
        String path,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<FieldViolation> errors,
        @JsonInclude(JsonInclude.Include.NON_NULL) SuggestedSlot suggestedSlot) {

    public ApiError {
        errors = errors == null ? List.of() : List.copyOf(errors);
    }

    public ApiError(
            Instant timestamp,
            int status,
            ErrorCode code,
            String message,
            String path,
            List<FieldViolation> errors) {
        this(timestamp, status, code, message, path, errors, null);
    }
}
