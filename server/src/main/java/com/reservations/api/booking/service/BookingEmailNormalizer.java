package com.reservations.api.booking.service;

import org.springframework.stereotype.Component;

import java.util.Locale;

@Component
public class BookingEmailNormalizer {

    public String normalize(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new IllegalArgumentException("rawEmail must not be null or blank");
        }
        return rawEmail.strip().toLowerCase(Locale.ROOT);
    }
}
