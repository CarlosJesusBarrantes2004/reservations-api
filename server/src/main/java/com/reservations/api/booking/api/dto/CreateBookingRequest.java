package com.reservations.api.booking.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public record CreateBookingRequest(
        @NotNull(message = "El recurso es obligatorio.")
        UUID resourceId,

        @NotNull(message = "El inicio del turno es obligatorio.")
        Instant startAt,

        @NotBlank(message = "El nombre del cliente es obligatorio.")
        @Size(max = 100, message = "El nombre del cliente no puede superar los 100 caracteres.")
        String clientName,

        @NotBlank(message = "El email es obligatorio.")
        @Email(message = "El email no tiene un formato válido.")
        @Size(max = 150, message = "El email no puede superar los 150 caracteres.")
        String email,

        @Size(max = 30, message = "El teléfono no puede superar los 30 caracteres.")
        String phone,

        @Size(max = 500, message = "La nota no puede superar los 500 caracteres.")
        String note) {

    public CreateBookingRequest {
        clientName = strip(clientName);
        email = strip(email);
        phone = stripToNull(phone);
        note = stripToNull(note);
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }

    private static String stripToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
