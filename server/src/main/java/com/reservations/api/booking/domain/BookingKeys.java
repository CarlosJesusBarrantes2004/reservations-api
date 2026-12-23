package com.reservations.api.booking.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class BookingKeys {

    private BookingKeys() {
    }

    public static String occupancyKey(UUID resourceId, Instant startAt) {
        Objects.requireNonNull(resourceId, "resourceId must not be null");
        Objects.requireNonNull(startAt, "startAt must not be null");
        return resourceId + "|" + startAt;
    }

    public static String terminalKey(UUID bookingId) {
        Objects.requireNonNull(bookingId, "bookingId must not be null");
        return "#" + bookingId;
    }
}
