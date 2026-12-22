package com.reservations.api.booking.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties(prefix = "bookings")
public record BookingProperties(@DefaultValue("PT5M") Duration pendingExpiration) {

    public BookingProperties {
        if (pendingExpiration == null || pendingExpiration.isZero() || pendingExpiration.isNegative()) {
            throw new IllegalArgumentException("bookings.pending-expiration must be greater than zero");
        }
    }
}
