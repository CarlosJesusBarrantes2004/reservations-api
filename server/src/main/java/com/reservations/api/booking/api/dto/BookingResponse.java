package com.reservations.api.booking.api.dto;

import com.reservations.api.booking.domain.BookingStatus;

import java.time.Instant;
import java.util.UUID;

public record BookingResponse(
        UUID id,
        Instant startAt,
        Instant endAt,
        BookingStatus status,
        String clientName,
        String email,
        String phone,
        String note,
        Instant expiresAt,
        Instant expiredAt,
        Instant createdAt,
        Instant confirmedAt,
        Instant cancelledAt,
        Instant reprogrammedAt,
        Instant previousStartAt,
        Instant previousEndAt) {
}
