package com.reservations.api.shared.error;

public record FieldViolation(String field, String message) {
}
