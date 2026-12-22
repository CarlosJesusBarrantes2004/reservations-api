package com.reservations.api.booking.domain;

import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import com.reservations.api.resource.domain.Slot;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class BookingSlotMatcherTest {

    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void matchesExactGeneratedSlotAndReturnsEndAtFromDuration() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "10:00")));

        Optional<Slot> result = BookingSlotMatcher.match(
                resource, Instant.parse("2026-12-21T09:00:00Z"));

        assertThat(result).contains(new Slot(
                Instant.parse("2026-12-21T09:00:00Z"),
                Instant.parse("2026-12-21T09:30:00Z")));
    }

    @Test
    void rejectsTimeThatDoesNotCoincideWithGeneratedGrid() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "10:00")));

        assertThat(BookingSlotMatcher.match(resource, Instant.parse("2026-12-21T09:15:00Z")))
                .isEmpty();
    }

    @Test
    void rejectsStartTimeInsideBufferBetweenSlots() {
        Resource resource = resource("UTC", 30, 10, List.of(
                window(DayOfWeek.MONDAY, "09:00", "11:00")));

        assertThat(BookingSlotMatcher.match(resource, Instant.parse("2026-12-21T09:30:00Z")))
                .isEmpty();
        assertThat(BookingSlotMatcher.match(resource, Instant.parse("2026-12-21T09:40:00Z")))
                .contains(new Slot(
                        Instant.parse("2026-12-21T09:40:00Z"),
                        Instant.parse("2026-12-21T10:10:00Z")));
    }

    @Test
    void rejectsSlotOnClosedDay() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "10:00")));

        assertThat(BookingSlotMatcher.match(resource, Instant.parse("2026-12-22T09:00:00Z")))
                .isEmpty();
    }

    @Test
    void rejectsLocalTimeThatDoesNotExistDuringDstGap() {
        Resource resource = resource("America/New_York", 30, 0, List.of(
                window(DayOfWeek.SUNDAY, "01:30", "03:30")));

        assertThat(BookingSlotMatcher.match(resource, Instant.parse("2026-03-08T06:30:00Z")))
                .isPresent();
        assertThat(BookingSlotMatcher.match(resource, Instant.parse("2026-03-08T07:30:00Z")))
                .isEmpty();
    }

    @Test
    void acceptsOnlyFirstOccurrenceOfRepeatedLocalTimeDuringDstOverlap() {
        Resource resource = resource("America/New_York", 30, 0, List.of(
                window(DayOfWeek.SUNDAY, "01:00", "02:30")));

        Optional<Slot> firstOccurrence = BookingSlotMatcher.match(
                resource, Instant.parse("2026-11-01T05:30:00Z"));
        Optional<Slot> secondOccurrence = BookingSlotMatcher.match(
                resource, Instant.parse("2026-11-01T06:30:00Z"));

        assertThat(firstOccurrence).contains(new Slot(
                Instant.parse("2026-11-01T05:30:00Z"),
                Instant.parse("2026-11-01T06:00:00Z")));
        assertThat(secondOccurrence).isEmpty();
    }

    @Test
    void matchesSlotCalculatedInResourceTimeZoneExpressedInUtc() {
        Resource resource = resource("America/New_York", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "00:00", "01:30")));

        Optional<Slot> result = BookingSlotMatcher.match(
                resource, Instant.parse("2026-06-15T04:30:00Z"));

        assertThat(result).contains(new Slot(
                Instant.parse("2026-06-15T04:30:00Z"),
                Instant.parse("2026-06-15T05:00:00Z")));
    }

    private static Resource resource(
            String timezone,
            int slotDurationMinutes,
            int bufferMinutes,
            List<ScheduleWindow> schedule) {
        return new Resource(
                "Cancha 1",
                "cancha 1",
                ResourceType.COURT,
                10,
                null,
                null,
                timezone,
                slotDurationMinutes,
                bufferMinutes,
                schedule,
                CREATED_AT);
    }

    private static ScheduleWindow window(DayOfWeek day, String opening, String closing) {
        return new ScheduleWindow(day, LocalTime.parse(opening), LocalTime.parse(closing));
    }
}
