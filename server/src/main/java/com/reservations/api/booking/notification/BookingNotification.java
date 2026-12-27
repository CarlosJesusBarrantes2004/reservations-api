package com.reservations.api.booking.notification;

import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingStatus;

import java.time.Instant;
import java.util.UUID;

public record BookingNotification(
        BookingEventType eventType,
        UUID bookingId,
        UUID resourceId,
        BookingStatus fromStatus,
        BookingStatus toStatus,
        Instant occurredAt,
        Instant startAt,
        Instant endAt,
        Instant previousStartAt,
        Instant previousEndAt) {
}
