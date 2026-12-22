package com.reservations.api.booking.domain;

import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.Slot;
import com.reservations.api.resource.domain.SlotGenerator;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;
import java.util.Optional;

public final class BookingSlotMatcher {

    private BookingSlotMatcher() {
    }

    public static Optional<Slot> match(Resource resource, Instant startAt) {
        Objects.requireNonNull(resource, "resource must not be null");
        Objects.requireNonNull(startAt, "startAt must not be null");
        ZoneId zone = ZoneId.of(resource.getTimezone());
        LocalDate localDate = startAt.atZone(zone).toLocalDate();
        Duration slotDuration = Duration.ofMinutes(resource.getSlotDurationMinutes());
        Duration buffer = Duration.ofMinutes(resource.getBufferMinutes());
        return SlotGenerator.generate(
                        resource.isActive(),
                        resource.getSchedule(),
                        zone,
                        slotDuration,
                        buffer,
                        localDate)
                .stream()
                .filter(slot -> slot.startAt().equals(startAt))
                .findFirst();
    }
}
