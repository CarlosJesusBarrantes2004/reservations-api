package com.reservations.api.booking.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfirmBookingRequest(
        @NotBlank(message = "El email es obligatorio.")
        @Email(message = "El email no tiene un formato válido.")
        @Size(max = 150, message = "El email no puede superar los 150 caracteres.")
        String email) {

    public ConfirmBookingRequest {
        if (email != null) {
            email = email.strip();
        }
    }
}
