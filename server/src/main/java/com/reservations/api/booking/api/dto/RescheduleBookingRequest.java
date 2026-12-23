package com.reservations.api.booking.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public record RescheduleBookingRequest(
        @NotNull(message = "El inicio del turno es obligatorio.")
        Instant startAt,

        @NotBlank(message = "El email es obligatorio.")
        @Email(message = "El email no tiene un formato válido.")
        @Size(max = 150, message = "El email no puede superar los 150 caracteres.")
        String email) {

    public RescheduleBookingRequest {
        if (email != null) {
            email = email.strip();
        }
    }
}
