package com.reservations.api.booking.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingDateRulesTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    @Test
    void acceptsRangeWithSameStartAndEndDate() {
        LocalDate from = LocalDate.of(2026, 12, 22);

        assertThat(BookingDateRules.isValidRange(from, from)).isTrue();
        assertThatCode(() -> BookingDateRules.validateRange(from, from)).doesNotThrowAnyException();
    }

    @Test
    void acceptsRangeOfExactlyThirtyDaysDifference() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = from.plusDays(30);

        assertThat(BookingDateRules.isValidRange(from, to)).isTrue();
        assertThatCode(() -> BookingDateRules.validateRange(from, to)).doesNotThrowAnyException();
    }

    @Test
    void rejectsRangeLongerThanThirtyDaysDifference() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = from.plusDays(31);

        assertThat(BookingDateRules.isValidRange(from, to)).isFalse();
        assertThatThrownBy(() -> BookingDateRules.validateRange(from, to))
                .isInstanceOf(InvalidDateRangeException.class);
    }

    @Test
    void rejectsRangeWhoseEndIsBeforeStart() {
        LocalDate from = LocalDate.of(2026, 12, 22);
        LocalDate to = LocalDate.of(2026, 12, 21);

        assertThat(BookingDateRules.isValidRange(from, to)).isFalse();
        assertThatThrownBy(() -> BookingDateRules.validateRange(from, to))
                .isInstanceOf(InvalidDateRangeException.class);
    }

    @Test
    void rejectsRangeWithNullBoundaries() {
        LocalDate date = LocalDate.of(2026, 12, 22);

        assertThat(BookingDateRules.isValidRange(null, date)).isFalse();
        assertThat(BookingDateRules.isValidRange(date, null)).isFalse();
        assertThatThrownBy(() -> BookingDateRules.validateRange(null, date))
                .isInstanceOf(InvalidDateRangeException.class);
    }

    @Test
    void resolvesLocalDateUsingResourceTimeZone() {
        Instant instant = Instant.parse("2026-06-15T02:00:00Z");

        assertThat(BookingDateRules.localDateOf(instant, UTC)).isEqualTo(LocalDate.of(2026, 6, 15));
        assertThat(BookingDateRules.localDateOf(instant, NEW_YORK)).isEqualTo(LocalDate.of(2026, 6, 14));
    }

    @Test
    void bookingWindowAcceptsCurrentLocalDayAndDayThirty() {
        Instant now = Instant.parse("2026-06-15T03:00:00Z");
        Instant startOfCurrentLocalDay = Instant.parse("2026-06-14T04:00:00Z");
        Instant startOfDayThirty = Instant.parse("2026-07-14T12:00:00Z");

        assertThat(BookingDateRules.withinBookingWindow(startOfCurrentLocalDay, now, NEW_YORK)).isTrue();
        assertThat(BookingDateRules.withinBookingWindow(startOfDayThirty, now, NEW_YORK)).isTrue();
    }

    @Test
    void bookingWindowRejectsPreviousDayAndDayThirtyOne() {
        Instant now = Instant.parse("2026-06-15T03:00:00Z");
        Instant previousLocalDay = Instant.parse("2026-06-13T04:00:00Z");
        Instant startOfDayThirtyOne = Instant.parse("2026-07-15T04:00:00Z");

        assertThat(BookingDateRules.withinBookingWindow(previousLocalDay, now, NEW_YORK)).isFalse();
        assertThat(BookingDateRules.withinBookingWindow(startOfDayThirtyOne, now, NEW_YORK)).isFalse();
    }

    @Test
    void bookingWindowUsesResourceTimeZoneForDateBoundary() {
        Instant now = Instant.parse("2026-06-15T02:00:00Z");
        Instant start = Instant.parse("2026-06-14T05:00:00Z");

        assertThat(BookingDateRules.withinBookingWindow(start, now, NEW_YORK)).isTrue();
        assertThat(BookingDateRules.withinBookingWindow(start, now, UTC)).isFalse();
    }
}
