package com.reservations.api.resource.api.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.reservations.api.resource.api.validation.ClosingAfterOpening;
import jakarta.validation.constraints.NotNull;

import java.time.DayOfWeek;
import java.time.LocalTime;

@ClosingAfterOpening
public record ScheduleWindowRequest(
        @NotNull(message = "El día de la semana es obligatorio.")
        DayOfWeek dayOfWeek,

        @NotNull(message = "La hora de apertura es obligatoria.")
        @JsonFormat(pattern = "HH:mm")
        LocalTime openingTime,

        @NotNull(message = "La hora de cierre es obligatoria.")
        @JsonFormat(pattern = "HH:mm")
        LocalTime closingTime) {
}
