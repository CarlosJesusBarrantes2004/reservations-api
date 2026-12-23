package com.reservations.api.booking.api.dto;

import java.time.Instant;

public record SlotAvailabilityResponse(
        Instant startAt,
        Instant endAt,
        boolean available) {
}
