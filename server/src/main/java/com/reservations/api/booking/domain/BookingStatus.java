package com.reservations.api.booking.domain;

public enum BookingStatus {
    PENDING,
    CONFIRMED,
    CANCELLED,
    EXPIRED;

    public boolean isActive() {
        return this == PENDING || this == CONFIRMED;
    }

    public boolean isTerminal() {
        return this == CANCELLED || this == EXPIRED;
    }

    public boolean blocksDeactivation() {
        return isActive();
    }
}
