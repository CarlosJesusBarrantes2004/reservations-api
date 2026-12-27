package com.reservations.api.booking.api.dto;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingEvent;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BookingEventMapperTest {

    private static final Instant RESOURCE_CREATED_AT = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant CREATED_AT = Instant.parse("2026-12-19T12:00:00Z");
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-19T12:02:00Z");
    private static final Instant START_AT = Instant.parse("2026-12-21T13:00:00Z");
    private static final Instant END_AT = Instant.parse("2026-12-21T14:00:00Z");
    private static final Instant PREVIOUS_START_AT = Instant.parse("2026-12-21T11:00:00Z");
    private static final Instant PREVIOUS_END_AT = Instant.parse("2026-12-21T12:00:00Z");
    private static final Duration SLOT_DURATION = Duration.ofMinutes(60);
    private static final Duration PENDING_EXPIRATION = Duration.ofMinutes(5);

    @Test
    void mapsCreatedEventWithNullFromStatusAndUtcSlotSnapshots() {
        Booking booking = booking();
        BookingEvent event = new BookingEvent(
                booking,
                booking.getResource().getId(),
                BookingEventType.CREATED,
                CREATED_AT,
                null,
                BookingStatus.PENDING,
                START_AT,
                END_AT,
                null,
                null);

        BookingEventResponse response = BookingEventMapper.toResponse(event);

        assertThat(response.eventType()).isEqualTo(BookingEventType.CREATED);
        assertThat(response.occurredAt()).isEqualTo(CREATED_AT);
        assertThat(response.fromStatus()).isNull();
        assertThat(response.toStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(response.startAt()).isEqualTo(START_AT);
        assertThat(response.endAt()).isEqualTo(END_AT);
        assertThat(response.previousStartAt()).isNull();
        assertThat(response.previousEndAt()).isNull();
    }

    @Test
    void mapsRescheduledEventWithPreviousAndNewSlots() {
        Booking booking = booking();
        BookingEvent event = new BookingEvent(
                booking,
                booking.getResource().getId(),
                BookingEventType.RESCHEDULED,
                OCCURRED_AT,
                BookingStatus.CONFIRMED,
                BookingStatus.CONFIRMED,
                START_AT,
                END_AT,
                PREVIOUS_START_AT,
                PREVIOUS_END_AT);

        BookingEventResponse response = BookingEventMapper.toResponse(event);

        assertThat(response.eventType()).isEqualTo(BookingEventType.RESCHEDULED);
        assertThat(response.occurredAt()).isEqualTo(OCCURRED_AT);
        assertThat(response.fromStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(response.toStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(response.startAt()).isEqualTo(START_AT);
        assertThat(response.endAt()).isEqualTo(END_AT);
        assertThat(response.previousStartAt()).isEqualTo(PREVIOUS_START_AT);
        assertThat(response.previousEndAt()).isEqualTo(PREVIOUS_END_AT);
    }

    @Test
    void mapsCancelledAndExpiredEventsWithTransitionStatuses() {
        Booking booking = booking();
        BookingEvent cancelled = new BookingEvent(
                booking,
                booking.getResource().getId(),
                BookingEventType.CANCELLED,
                OCCURRED_AT,
                BookingStatus.CONFIRMED,
                BookingStatus.CANCELLED,
                START_AT,
                END_AT,
                null,
                null);
        BookingEvent expired = new BookingEvent(
                booking,
                booking.getResource().getId(),
                BookingEventType.EXPIRED,
                OCCURRED_AT.plusSeconds(60),
                BookingStatus.PENDING,
                BookingStatus.EXPIRED,
                START_AT,
                END_AT,
                null,
                null);

        BookingEventResponse cancelledResponse = BookingEventMapper.toResponse(cancelled);
        BookingEventResponse expiredResponse = BookingEventMapper.toResponse(expired);

        assertThat(cancelledResponse.eventType()).isEqualTo(BookingEventType.CANCELLED);
        assertThat(cancelledResponse.fromStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(cancelledResponse.toStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(expiredResponse.eventType()).isEqualTo(BookingEventType.EXPIRED);
        assertThat(expiredResponse.fromStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(expiredResponse.toStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expiredResponse.previousStartAt()).isNull();
        assertThat(expiredResponse.previousEndAt()).isNull();
    }

    @Test
    void responseExposesOnlyEventContractFieldsAndNoPersonalData() {
        Booking booking = booking();
        BookingEvent event = new BookingEvent(
                booking,
                booking.getResource().getId(),
                BookingEventType.CREATED,
                CREATED_AT,
                null,
                BookingStatus.PENDING,
                START_AT,
                END_AT,
                null,
                null);

        BookingEventResponse response = BookingEventMapper.toResponse(event);

        assertThat(componentNames(BookingEventResponse.class))
                .containsExactly(
                        "eventType",
                        "occurredAt",
                        "fromStatus",
                        "toStatus",
                        "startAt",
                        "endAt",
                        "previousStartAt",
                        "previousEndAt");
        assertThat(componentNames(BookingEventResponse.class))
                .doesNotContain(
                        "bookingId",
                        "resourceId",
                        "clientName",
                        "email",
                        "phone",
                        "note");
        assertThat(response.toString())
                .doesNotContain("Ana Pérez")
                .doesNotContain("ana@example.com")
                .doesNotContain("+5491112345678")
                .doesNotContain("Primera visita");
    }

    private static List<String> componentNames(Class<? extends Record> type) {
        return Arrays.stream(type.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
    }

    private static Booking booking() {
        return new Booking(
                resource(),
                START_AT,
                END_AT,
                "Ana Pérez",
                "ana@example.com",
                "ana@example.com",
                "+5491112345678",
                "Primera visita",
                PENDING_EXPIRATION,
                CREATED_AT);
    }

    private static Resource resource() {
        return new Resource(
                "Cancha 1",
                "cancha 1",
                ResourceType.COURT,
                10,
                null,
                null,
                "America/Argentina/Buenos_Aires",
                60,
                0,
                List.of(new ScheduleWindow(
                        DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))),
                RESOURCE_CREATED_AT);
    }
}
