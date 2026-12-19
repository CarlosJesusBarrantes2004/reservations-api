package com.reservations.api.resource.domain;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public final class SlotGenerator {

	private SlotGenerator() {
	}

	public static List<Slot> generate(
			boolean active,
			List<ScheduleWindow> windows,
			ZoneId zone,
			Duration slotDuration,
			Duration buffer,
			LocalDate localDate) {
		Objects.requireNonNull(windows, "windows must not be null");
		Objects.requireNonNull(zone, "zone must not be null");
		Objects.requireNonNull(slotDuration, "slotDuration must not be null");
		Objects.requireNonNull(buffer, "buffer must not be null");
		Objects.requireNonNull(localDate, "localDate must not be null");

		if (slotDuration.isZero() || slotDuration.isNegative()) {
			throw new IllegalArgumentException("slotDuration must be positive");
		}
		if (buffer.isNegative()) {
			throw new IllegalArgumentException("buffer must not be negative");
		}
		if (!active) {
			return List.of();
		}

		ScheduleWindow window = windows.stream()
				.filter(candidate -> candidate.getDayOfWeek() == localDate.getDayOfWeek())
				.findFirst()
				.orElse(null);
		if (window == null) {
			return List.of();
		}

		LocalDateTime localOpen = LocalDateTime.of(localDate, window.getOpeningTime());
		LocalDateTime localClose = LocalDateTime.of(localDate, window.getClosingTime());
		List<Slot> slots = new ArrayList<>();
		LocalDateTime cursor = localOpen;
		while (!cursor.plus(slotDuration).isAfter(localClose)) {
			Instant start = resolveLocal(cursor, zone);
			if (start != null) {
				slots.add(new Slot(start, start.plus(slotDuration)));
			}
			cursor = cursor.plus(slotDuration).plus(buffer);
		}
		return List.copyOf(slots);
	}

	public static boolean fitsAtLeastOneSlot(ScheduleWindow window, Duration slotDuration, Duration buffer) {
		Objects.requireNonNull(window, "window must not be null");
		Objects.requireNonNull(slotDuration, "slotDuration must not be null");
		Objects.requireNonNull(buffer, "buffer must not be null");
		Duration windowLength = Duration.between(window.getOpeningTime(), window.getClosingTime());
		return slotDuration.plus(buffer).compareTo(windowLength) <= 0;
	}

	private static Instant resolveLocal(LocalDateTime local, ZoneId zone) {
		ZoneRules rules = zone.getRules();
		List<ZoneOffset> offsets = rules.getValidOffsets(local);
		if (offsets.isEmpty()) {
			return null;
		}
		if (offsets.size() == 1) {
			return local.toInstant(offsets.getFirst());
		}
		return offsets.stream()
				.map(local::toInstant)
				.min(Comparator.naturalOrder())
				.orElse(null);
	}

}
