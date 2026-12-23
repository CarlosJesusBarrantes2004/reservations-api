package com.reservations.api.booking.api.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreateBookingRequestValidationTest {

    private static final UUID RESOURCE_ID = UUID.fromString("6f1c8d2e-3b4a-4c5d-8e9f-0a1b2c3d4e5f");
    private static final Instant START_AT = Instant.parse("2026-12-20T14:00:00Z");

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void acceptsValidRequest() {
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", "Ana.Perez@Example.com",
                "+5491112345678", "Primera visita")))
                .isEmpty();
    }

    @Test
    void acceptsRequestWithoutOptionalPhoneAndNote() {
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", "ana@example.com", null, null)))
                .isEmpty();
    }

    @Test
    void stripsTextFieldsAndStoresBlankOptionalFieldsAsNull() {
        CreateBookingRequest request = request(
                RESOURCE_ID, START_AT, "  Ana Pérez  ", "  Ana.Perez@Example.com  ",
                "  +5491112345678  ", "  Primera visita  ");
        assertThat(request.clientName()).isEqualTo("Ana Pérez");
        assertThat(request.email()).isEqualTo("Ana.Perez@Example.com");
        assertThat(request.phone()).isEqualTo("+5491112345678");
        assertThat(request.note()).isEqualTo("Primera visita");

        CreateBookingRequest blanks = request(
                RESOURCE_ID, START_AT, "Ana Pérez", "ana@example.com", "   ", "");
        assertThat(blanks.phone()).isNull();
        assertThat(blanks.note()).isNull();
    }

    @Test
    void rejectsMissingRequiredFields() {
        assertThat(violations(request(
                null, START_AT, "Ana Pérez", "ana@example.com", null, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("resourceId"));
        assertThat(violations(request(
                RESOURCE_ID, null, "Ana Pérez", "ana@example.com", null, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("startAt"));
    }

    @Test
    void rejectsBlankClientName() {
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "", "ana@example.com", null, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("clientName"));
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "   ", "ana@example.com", null, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("clientName"));
    }

    @Test
    void acceptsClientNameOfMaximumLength() {
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "a".repeat(100), "ana@example.com", null, null)))
                .isEmpty();
    }

    @Test
    void rejectsClientNameLongerThanMaximumLength() {
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "a".repeat(101), "ana@example.com", null, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("clientName"));
    }

    @Test
    void rejectsBlankOrMalformedEmail() {
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", "", null, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", "   ", null, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", "no-es-un-email", null, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email"));
    }

    @Test
    void acceptsEmailOfMaximumLength() {
        String maxEmail = validEmailOfLength(150);

        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", maxEmail, null, null)))
                .isEmpty();
    }

    @Test
    void rejectsEmailLongerThanMaximumLength() {
        String email = validEmailOfLength(151);

        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", email, null, null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("email")
                        && violation.getMessage().contains("150"));
    }

    @Test
    void acceptsPhoneAndNoteAtMaximumLength() {
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", "ana@example.com",
                "1".repeat(30), "n".repeat(500))))
                .isEmpty();
    }

    @Test
    void rejectsPhoneAndNoteLongerThanMaximumLength() {
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", "ana@example.com",
                "1".repeat(31), null)))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("phone"));
        assertThat(violations(request(
                RESOURCE_ID, START_AT, "Ana Pérez", "ana@example.com",
                null, "n".repeat(501))))
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("note"));
    }

    private Set<ConstraintViolation<CreateBookingRequest>> violations(CreateBookingRequest request) {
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

    private static CreateBookingRequest request(
            UUID resourceId,
            Instant startAt,
            String clientName,
            String email,
            String phone,
            String note) {
        return new CreateBookingRequest(resourceId, startAt, clientName, email, phone, note);
    }
}
