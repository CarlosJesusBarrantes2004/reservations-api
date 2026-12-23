package com.reservations.api.booking.domain;

import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import com.reservations.api.resource.domain.Slot;
import com.reservations.api.shared.error.SuggestedSlot;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class SlotSuggestionResolverTest {

    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void suggestsFirstFreeSlotStrictlyAfterConflictedSlot() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "11:00")));

        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-12-21T09:00:00Z"),
                Instant.parse("2026-12-21T08:00:00Z"),
                List.of(
                        new Slot(Instant.parse("2026-12-21T09:00:00Z"), Instant.parse("2026-12-21T09:30:00Z")),
                        new Slot(Instant.parse("2026-12-21T09:30:00Z"), Instant.parse("2026-12-21T10:00:00Z"))));

        assertThat(result).contains(new SuggestedSlot(
                Instant.parse("2026-12-21T10:00:00Z"),
                Instant.parse("2026-12-21T10:30:00Z")));
    }

    @Test
    void suggestsNextSlotWhenFollowingSlotIsFree() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "11:00")));

        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-12-21T09:00:00Z"),
                Instant.parse("2026-12-21T08:00:00Z"),
                List.of(new Slot(
                        Instant.parse("2026-12-21T09:00:00Z"),
                        Instant.parse("2026-12-21T09:30:00Z"))));

        assertThat(result).contains(new SuggestedSlot(
                Instant.parse("2026-12-21T09:30:00Z"),
                Instant.parse("2026-12-21T10:00:00Z")));
    }

    @Test
    void neverSuggestsEarlierSlots() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "10:00")));

        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-12-21T09:30:00Z"),
                Instant.parse("2026-12-21T08:00:00Z"),
                List.of(new Slot(
                        Instant.parse("2026-12-21T09:30:00Z"),
                        Instant.parse("2026-12-21T10:00:00Z"))));

        assertThat(result).isEmpty();
    }

    @Test
    void ignoresCandidatesThatDidNotStartAfterNow() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "11:00")));

        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-12-21T09:00:00Z"),
                Instant.parse("2026-12-21T09:45:00Z"),
                List.of(new Slot(
                        Instant.parse("2026-12-21T09:00:00Z"),
                        Instant.parse("2026-12-21T09:30:00Z"))));

        assertThat(result).contains(new SuggestedSlot(
                Instant.parse("2026-12-21T10:00:00Z"),
                Instant.parse("2026-12-21T10:30:00Z")));
    }

    @Test
    void excludesCandidateStartingExactlyAtNow() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "11:00")));

        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-12-21T09:00:00Z"),
                Instant.parse("2026-12-21T09:30:00Z"),
                List.of(new Slot(
                        Instant.parse("2026-12-21T09:00:00Z"),
                        Instant.parse("2026-12-21T09:30:00Z"))));

        assertThat(result).contains(new SuggestedSlot(
                Instant.parse("2026-12-21T10:00:00Z"),
                Instant.parse("2026-12-21T10:30:00Z")));
    }

    @Test
    void skipsOccupiedSlotsIncludingOverlapBoundaries() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "11:00")));

        // Slot 10:00-10:30 overlaps [10:00, 10:30); 10:30-11:00 only touches the occupation end.
        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-12-21T09:00:00Z"),
                Instant.parse("2026-12-21T08:00:00Z"),
                List.of(
                        new Slot(Instant.parse("2026-12-21T09:00:00Z"), Instant.parse("2026-12-21T09:30:00Z")),
                        new Slot(Instant.parse("2026-12-21T09:30:00Z"), Instant.parse("2026-12-21T10:00:00Z")),
                        new Slot(Instant.parse("2026-12-21T10:00:00Z"), Instant.parse("2026-12-21T10:30:00Z"))));

        assertThat(result).contains(new SuggestedSlot(
                Instant.parse("2026-12-21T10:30:00Z"),
                Instant.parse("2026-12-21T11:00:00Z")));
    }

    @Test
    void returnsEmptyWhenOnlyEarlierSlotsAreFree() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "11:00")));

        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-12-21T10:30:00Z"),
                Instant.parse("2026-12-21T08:00:00Z"),
                List.of(new Slot(
                        Instant.parse("2026-12-21T10:30:00Z"),
                        Instant.parse("2026-12-21T11:00:00Z"))));

        assertThat(result).isEmpty();
    }

    @Test
    void doesNotSuggestSlotsFromAnotherLocalDay() {
        Resource resource = resource("UTC", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "09:00", "10:00"),
                window(DayOfWeek.TUESDAY, "09:00", "10:00")));

        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-12-21T09:30:00Z"),
                Instant.parse("2026-12-21T08:00:00Z"),
                List.of(new Slot(
                        Instant.parse("2026-12-21T09:30:00Z"),
                        Instant.parse("2026-12-21T10:00:00Z"))));

        assertThat(result).isEmpty();
    }

    @Test
    void usesResourceTimeZoneToDetermineLocalDay() {
        Resource resource = resource("America/New_York", 30, 0, List.of(
                window(DayOfWeek.MONDAY, "20:00", "21:30")));

        // 2026-12-21 20:30 local in New York is 2026-12-22T01:30Z; the local day is still Monday.
        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-12-22T01:30:00Z"),
                Instant.parse("2026-12-22T01:00:00Z"),
                List.of(new Slot(
                        Instant.parse("2026-12-22T01:30:00Z"),
                        Instant.parse("2026-12-22T02:00:00Z"))));

        assertThat(result).contains(new SuggestedSlot(
                Instant.parse("2026-12-22T02:00:00Z"),
                Instant.parse("2026-12-22T02:30:00Z")));
    }

    @Test
    void handlesDstRepeatedHourUsingOnlyFirstOccurrence() {
        Resource resource = resource("America/New_York", 30, 0, List.of(
                window(DayOfWeek.SUNDAY, "01:00", "02:30")));

        // On 2026-11-01 the 01:00-01:30 local slot repeats; only the first occurrence is reservable.
        Optional<SuggestedSlot> result = SlotSuggestionResolver.resolve(
                resource,
                Instant.parse("2026-11-01T05:30:00Z"),
                Instant.parse("2026-11-01T04:00:00Z"),
                List.of(
                        new Slot(Instant.parse("2026-11-01T05:00:00Z"), Instant.parse("2026-11-01T05:30:00Z")),
                        new Slot(Instant.parse("2026-11-01T05:30:00Z"), Instant.parse("2026-11-01T06:00:00Z"))));

        assertThat(result).contains(new SuggestedSlot(
                Instant.parse("2026-11-01T07:00:00Z"),
                Instant.parse("2026-11-01T07:30:00Z")));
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
