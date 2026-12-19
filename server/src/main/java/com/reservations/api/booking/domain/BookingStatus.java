package com.reservations.api.booking.domain;

public enum BookingStatus {
    PENDING,
    CONFIRMED,
    CANCELLED,
    EXPIRED;

    public boolean blocksDeactivation() {
        return this == PENDING || this == CONFIRMED;
    }
}
