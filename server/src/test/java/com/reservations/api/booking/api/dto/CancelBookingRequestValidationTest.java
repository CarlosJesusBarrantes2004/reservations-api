package com.reservations.api.booking.api.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CancelBookingRequestValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void acceptsValidEmailAndStripsOuterWhitespace() {
        CancelBookingRequest request = new CancelBookingRequest("  Ana.Perez@Example.com  ");

        assertThat(request.email()).isEqualTo("Ana.Perez@Example.com");
        assertThat(violations(request)).isEmpty();
    }

    @Test
    void rejectsNullBlankAndMalformedEmail() {
        assertThat(violations(new CancelBookingRequest(null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
        assertThat(violations(new CancelBookingRequest("   ")))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
        assertThat(violations(new CancelBookingRequest("not-an-email")))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
    }

    @Test
    void enforcesEmailLengthLimit() {
        String maxEmail = validEmailOfLength(150);
        String tooLong = validEmailOfLength(151);

        assertThat(violations(new CancelBookingRequest(maxEmail))).isEmpty();
        assertThat(violations(new CancelBookingRequest(tooLong)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email")
                        && violation.getMessage().contains("150"));
    }

    private Set<ConstraintViolation<CancelBookingRequest>> violations(CancelBookingRequest request) {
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
