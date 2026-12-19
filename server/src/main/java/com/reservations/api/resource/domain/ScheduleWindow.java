package com.reservations.api.resource.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Objects;

@Embeddable
public class ScheduleWindow {

	@Enumerated(EnumType.STRING)
	@Column(name = "day_of_week", nullable = false, length = 9)
	private DayOfWeek dayOfWeek;

	@Column(name = "opening_time", nullable = false)
	private LocalTime openingTime;

	@Column(name = "closing_time", nullable = false)
	private LocalTime closingTime;

	protected ScheduleWindow() {
	}

	public ScheduleWindow(DayOfWeek dayOfWeek, LocalTime openingTime, LocalTime closingTime) {
		this.dayOfWeek = Objects.requireNonNull(dayOfWeek, "dayOfWeek must not be null");
		this.openingTime = Objects.requireNonNull(openingTime, "openingTime must not be null");
		this.closingTime = Objects.requireNonNull(closingTime, "closingTime must not be null");
	}

	public DayOfWeek getDayOfWeek() {
		return dayOfWeek;
	}

	public LocalTime getOpeningTime() {
		return openingTime;
	}

	public LocalTime getClosingTime() {
		return closingTime;
	}

}
