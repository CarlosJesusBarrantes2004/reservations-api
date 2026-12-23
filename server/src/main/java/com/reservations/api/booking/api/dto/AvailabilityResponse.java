package com.reservations.api.booking.api.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AvailabilityResponse(
        UUID resourceId,
        LocalDate from,
        LocalDate to,
        List<SlotAvailabilityResponse> slots) {
}
