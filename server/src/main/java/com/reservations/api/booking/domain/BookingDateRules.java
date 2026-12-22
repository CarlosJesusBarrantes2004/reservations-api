package com.reservations.api.booking.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

public final class BookingDateRules {

    private static final int MAX_RANGE_DAYS = 30;

    private BookingDateRules() {
    }

    public static boolean isValidRange(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            return false;
        }
        return !to.isBefore(from) && !to.isAfter(from.plusDays(MAX_RANGE_DAYS));
    }

    public static void validateRange(LocalDate from, LocalDate to) {
        if (!isValidRange(from, to)) {
            throw new InvalidDateRangeException();
        }
    }

    public static LocalDate localDateOf(Instant instant, ZoneId zone) {
        Objects.requireNonNull(instant, "instant must not be null");
        Objects.requireNonNull(zone, "zone must not be null");
        return instant.atZone(zone).toLocalDate();
    }

    public static boolean withinBookingWindow(Instant startAt, Instant now, ZoneId zone) {
        Objects.requireNonNull(startAt, "startAt must not be null");
        Objects.requireNonNull(now, "now must not be null");
        Objects.requireNonNull(zone, "zone must not be null");
        LocalDate today = localDateOf(now, zone);
        LocalDate startDate = localDateOf(startAt, zone);
        return !startDate.isBefore(today) && !startDate.isAfter(today.plusDays(MAX_RANGE_DAYS));
    }
}
