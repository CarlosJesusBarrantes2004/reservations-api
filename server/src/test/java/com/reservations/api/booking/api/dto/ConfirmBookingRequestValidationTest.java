package com.reservations.api.booking.api.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ConfirmBookingRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void acceptsValidEmailAndStripsOuterWhitespace() {
        ConfirmBookingRequest request = new ConfirmBookingRequest("  Ana.Perez@Example.com  ");

        assertThat(request.email()).isEqualTo("Ana.Perez@Example.com");
        assertThat(violations(request)).isEmpty();
    }

    @Test
    void rejectsNullBlankAndMalformedEmail() {
        assertThat(violations(new ConfirmBookingRequest(null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
        assertThat(violations(new ConfirmBookingRequest("   ")))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
        assertThat(violations(new ConfirmBookingRequest("not-an-email")))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
    }

    @Test
    void enforcesEmailLengthLimit() {
        String maxEmail = validEmailOfLength(150);
        String tooLong = validEmailOfLength(151);

        assertThat(violations(new ConfirmBookingRequest(maxEmail))).isEmpty();
        assertThat(violations(new ConfirmBookingRequest(tooLong)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email")
                        && violation.getMessage().contains("150"));
    }

    private Set<ConstraintViolation<ConfirmBookingRequest>> violations(ConfirmBookingRequest request) {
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
