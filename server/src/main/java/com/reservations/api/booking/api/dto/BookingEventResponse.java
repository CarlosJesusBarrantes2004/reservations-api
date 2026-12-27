package com.reservations.api.booking.api.dto;

import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingStatus;

import java.time.Instant;

public record BookingEventResponse(
        BookingEventType eventType,
        Instant occurredAt,
        BookingStatus fromStatus,
        BookingStatus toStatus,
        Instant startAt,
        Instant endAt,
        Instant previousStartAt,
        Instant previousEndAt) {
}
