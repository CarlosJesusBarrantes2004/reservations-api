package com.reservations.api.booking.api.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RescheduleBookingRequestValidationTest {

    private static final Instant START_AT = Instant.parse("2026-12-21T15:00:00Z");

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void acceptsValidRequestAndStripsEmailOuterWhitespace() {
        RescheduleBookingRequest request = new RescheduleBookingRequest(
                START_AT, "  Ana.Perez@Example.com  ");

        assertThat(request.startAt()).isEqualTo(START_AT);
        assertThat(request.email()).isEqualTo("Ana.Perez@Example.com");
        assertThat(violations(request)).isEmpty();
    }

    @Test
    void rejectsMissingStartAt() {
        assertThat(violations(new RescheduleBookingRequest(null, "ana@example.com")))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("startAt"));
    }

    @Test
    void rejectsNullBlankAndMalformedEmail() {
        assertThat(violations(new RescheduleBookingRequest(START_AT, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
        assertThat(violations(new RescheduleBookingRequest(START_AT, "   ")))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
        assertThat(violations(new RescheduleBookingRequest(START_AT, "not-an-email")))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
    }

    @Test
    void enforcesEmailLengthLimit() {
        String maxEmail = validEmailOfLength(150);
        String tooLong = validEmailOfLength(151);

        assertThat(violations(new RescheduleBookingRequest(START_AT, maxEmail))).isEmpty();
        assertThat(violations(new RescheduleBookingRequest(START_AT, tooLong)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email")
                        && violation.getMessage().contains("150"));
    }

    private Set<ConstraintViolation<RescheduleBookingRequest>> violations(RescheduleBookingRequest request) {
        return validator.validate(request);
    }

    private static String validEmailOfLength(int totalLength) {
        int localLength = 64;
        int domainLength = totalLength - localLength - 1;
        String email = "a".repeat(localLength) + "@" + "b".repeat(63) + "."
                + "c".repeat(domainLength - 64);
        assertThat(email).hasSize(totalLength);
        return email;
    }
}
