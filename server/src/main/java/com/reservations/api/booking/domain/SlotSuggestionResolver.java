package com.reservations.api.booking.domain;

import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.Slot;
import com.reservations.api.resource.domain.SlotGenerator;
import com.reservations.api.shared.error.SuggestedSlot;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;

public final class SlotSuggestionResolver {

    private SlotSuggestionResolver() {
    }

    public static Optional<SuggestedSlot> resolve(
            Resource resource,
            Instant conflictedStartAt,
            Instant now,
            Collection<Slot> occupiedIntervals) {
        Objects.requireNonNull(resource, "resource must not be null");
        Objects.requireNonNull(conflictedStartAt, "conflictedStartAt must not be null");
        Objects.requireNonNull(now, "now must not be null");
        Objects.requireNonNull(occupiedIntervals, "occupiedIntervals must not be null");

        ZoneId zone = ZoneId.of(resource.getTimezone());
        LocalDate localDate = conflictedStartAt.atZone(zone).toLocalDate();
        Duration slotDuration = Duration.ofMinutes(resource.getSlotDurationMinutes());
        Duration buffer = Duration.ofMinutes(resource.getBufferMinutes());

        return SlotGenerator.generate(
                        true,
                        resource.getSchedule(),
                        zone,
                        slotDuration,
                        buffer,
                        localDate)
                .stream()
                .filter(candidate -> candidate.startAt().isAfter(conflictedStartAt))
                .filter(candidate -> candidate.startAt().isAfter(now))
                .filter(candidate -> occupiedIntervals.stream().noneMatch(occupied -> overlaps(candidate, occupied)))
                .sorted(Comparator.comparing(Slot::startAt))
                .findFirst()
                .map(candidate -> new SuggestedSlot(candidate.startAt(), candidate.endAt()));
    }

    private static boolean overlaps(Slot candidate, Slot occupied) {
        Objects.requireNonNull(occupied, "occupied interval must not be null");
        return candidate.startAt().isBefore(occupied.endAt())
                && occupied.startAt().isBefore(candidate.endAt());
    }
}
