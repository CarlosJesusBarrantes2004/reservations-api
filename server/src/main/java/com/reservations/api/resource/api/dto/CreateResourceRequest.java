package com.reservations.api.resource.api.dto;

import com.reservations.api.resource.api.validation.UniqueDays;
import com.reservations.api.resource.api.validation.ValidTimeZone;
import com.reservations.api.resource.domain.ResourceType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

@UniqueDays
public record CreateResourceRequest(
        @NotBlank(message = "El nombre es obligatorio.")
        @Size(max = 100, message = "El nombre no puede superar los 100 caracteres.")
        String name,

        @NotNull(message = "El tipo es obligatorio.")
        ResourceType type,

        @NotNull(message = "La capacidad es obligatoria.")
        @Min(value = 1, message = "La capacidad debe ser al menos 1.")
        Integer capacity,

        @Size(max = 150, message = "La ubicación no puede superar los 150 caracteres.")
        String location,

        @Size(max = 500, message = "La descripción no puede superar los 500 caracteres.")
        String description,

        @NotBlank(message = "La zona horaria es obligatoria.")
        @ValidTimeZone(message = "La zona horaria no es válida.")
        String timezone,

        @NotNull(message = "La duración de turno es obligatoria.")
        @Min(value = 1, message = "La duración de turno debe ser mayor que cero.")
        Integer slotDurationMinutes,

        @NotNull(message = "El margen es obligatorio.")
        @Min(value = 0, message = "El margen debe ser mayor o igual que cero.")
        Integer bufferMinutes,

        @NotEmpty(message = "Debe informar al menos un día de atención.")
        List<@Valid ScheduleWindowRequest> schedule) {

    public CreateResourceRequest {
        if (name != null) {
            name = name.strip();
        }
    }
}
