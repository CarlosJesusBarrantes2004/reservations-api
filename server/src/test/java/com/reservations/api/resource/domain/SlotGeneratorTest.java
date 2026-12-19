package com.reservations.api.resource.domain;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SlotGeneratorTest {

	private static final ZoneId UTC = ZoneId.of("UTC");

	@Test
	void generatesExactlyOneSlotWhenWindowMatchesDuration() {
		ScheduleWindow window = window(DayOfWeek.MONDAY, "09:00", "09:30");

		List<Slot> slots = SlotGenerator.generate(
				true,
				List.of(window),
				UTC,
				Duration.ofMinutes(30),
				Duration.ZERO,
				LocalDate.of(2026, 12, 21));

		assertThat(slots).containsExactly(new Slot(
				Instant.parse("2026-12-21T09:00:00Z"),
				Instant.parse("2026-12-21T09:30:00Z")));
	}

	@Test
	void discardsRemainingWindowWhenDurationPlusBufferDoesNotFit() {
		ScheduleWindow window = window(DayOfWeek.MONDAY, "09:00", "10:00");

		List<Slot> slots = SlotGenerator.generate(
				true,
				List.of(window),
				UTC,
				Duration.ofMinutes(40),
				Duration.ofMinutes(10),
				LocalDate.of(2026, 12, 21));

		assertThat(slots).containsExactly(new Slot(
				Instant.parse("2026-12-21T09:00:00Z"),
				Instant.parse("2026-12-21T09:40:00Z")));
	}

	@Test
	void generatesConsecutiveSlotsAndAppliesBufferBetweenThem() {
		ScheduleWindow window = window(DayOfWeek.MONDAY, "09:00", "10:00");

		List<Slot> withoutBuffer = SlotGenerator.generate(
				true,
				List.of(window),
				UTC,
				Duration.ofMinutes(30),
				Duration.ZERO,
				LocalDate.of(2026, 12, 21));

		assertThat(withoutBuffer).containsExactly(
				new Slot(Instant.parse("2026-12-21T09:00:00Z"), Instant.parse("2026-12-21T09:30:00Z")),
				new Slot(Instant.parse("2026-12-21T09:30:00Z"), Instant.parse("2026-12-21T10:00:00Z")));

		List<Slot> withBuffer = SlotGenerator.generate(
				true,
				List.of(window),
				UTC,
				Duration.ofMinutes(30),
				Duration.ofMinutes(10),
				LocalDate.of(2026, 12, 21));

		assertThat(withBuffer).containsExactly(
				new Slot(Instant.parse("2026-12-21T09:00:00Z"), Instant.parse("2026-12-21T09:30:00Z")));
	}

	@Test
	void returnsEmptyListForClosedDay() {
		ScheduleWindow monday = window(DayOfWeek.MONDAY, "09:00", "18:00");

		List<Slot> slots = SlotGenerator.generate(
				true,
				List.of(monday),
				UTC,
				Duration.ofMinutes(30),
				Duration.ZERO,
				LocalDate.of(2026, 12, 22));

		assertThat(slots).isEmpty();
	}

	@Test
	void returnsEmptyListForInactiveResource() {
		ScheduleWindow window = window(DayOfWeek.MONDAY, "09:00", "18:00");

		List<Slot> slots = SlotGenerator.generate(
				false,
				List.of(window),
				UTC,
				Duration.ofMinutes(30),
				Duration.ZERO,
				LocalDate.of(2026, 12, 21));

		assertThat(slots).isEmpty();
	}

	@Test
	void bufferIsNotPartOfSlotInterval() {
		ScheduleWindow window = window(DayOfWeek.MONDAY, "09:00", "11:00");

		List<Slot> slots = SlotGenerator.generate(
				true,
				List.of(window),
				UTC,
				Duration.ofMinutes(55),
				Duration.ofMinutes(10),
				LocalDate.of(2026, 12, 21));

		assertThat(slots).hasSize(2);
		assertThat(slots.getFirst().endAt()).isEqualTo(slots.getFirst().startAt().plus(Duration.ofMinutes(55)));
		assertThat(slots.get(1).startAt()).isEqualTo(slots.getFirst().endAt().plus(Duration.ofMinutes(10)));
	}

	@Test
	void omitsSlotDuringDstGapAndKeepsCadence() {
		ZoneId newYork = ZoneId.of("America/New_York");
		ScheduleWindow window = window(DayOfWeek.SUNDAY, "01:30", "03:30");

		List<Slot> slots = SlotGenerator.generate(
				true,
				List.of(window),
				newYork,
				Duration.ofMinutes(30),
				Duration.ZERO,
				LocalDate.of(2026, 3, 8));

		assertThat(slots).extracting(Slot::startAt).containsExactly(
				Instant.parse("2026-03-08T06:30:00Z"),
				Instant.parse("2026-03-08T07:00:00Z"));
	}

	@Test
	void choosesFirstOccurrenceForRepeatedLocalTimeDuringDstOverlap() {
		ZoneId newYork = ZoneId.of("America/New_York");
		ScheduleWindow window = window(DayOfWeek.SUNDAY, "01:00", "02:30");

		List<Slot> slots = SlotGenerator.generate(
				true,
				List.of(window),
				newYork,
				Duration.ofMinutes(30),
				Duration.ZERO,
				LocalDate.of(2026, 11, 1));

		assertThat(slots).hasSize(3);
		assertThat(slots.get(1).startAt()).isEqualTo(Instant.parse("2026-11-01T05:30:00Z"));
		assertThat(slots.get(1).endAt()).isEqualTo(Instant.parse("2026-11-01T06:00:00Z"));
	}

	@Test
	void calculatesSlotsInResourceLocalTimeNotUtc() {
		ZoneId newYork = ZoneId.of("America/New_York");
		ScheduleWindow window = window(DayOfWeek.MONDAY, "00:00", "01:30");

		List<Slot> slots = SlotGenerator.generate(
				true,
				List.of(window),
				newYork,
				Duration.ofMinutes(30),
				Duration.ZERO,
				LocalDate.of(2026, 6, 15));

		assertThat(slots).extracting(Slot::startAt).containsExactly(
				Instant.parse("2026-06-15T04:00:00Z"),
				Instant.parse("2026-06-15T04:30:00Z"),
				Instant.parse("2026-06-15T05:00:00Z"));
	}

	@Test
	void fitsAtLeastOneSlotChecksDurationPlusBufferAgainstWindowLength() {
		ScheduleWindow window = window(DayOfWeek.MONDAY, "09:00", "10:00");

		assertThat(SlotGenerator.fitsAtLeastOneSlot(window, Duration.ofMinutes(50), Duration.ofMinutes(11)))
				.isFalse();
		assertThat(SlotGenerator.fitsAtLeastOneSlot(window, Duration.ofMinutes(50), Duration.ofMinutes(10)))
				.isTrue();
	}

	private static ScheduleWindow window(DayOfWeek day, String opening, String closing) {
		return new ScheduleWindow(day, LocalTime.parse(opening), LocalTime.parse(closing));
	}

}
