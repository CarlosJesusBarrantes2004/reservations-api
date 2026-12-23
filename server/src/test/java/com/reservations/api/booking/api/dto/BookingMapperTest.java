package com.reservations.api.booking.api.dto;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BookingMapperTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Instant START_AT = Instant.parse("2026-12-20T14:00:00Z");
    private static final Duration SLOT_DURATION = Duration.ofMinutes(30);
    private static final Duration PENDING_EXPIRATION = Duration.ofMinutes(5);
    private static final String CLIENT_NAME = "Ana Pérez";
    private static final String EMAIL = "Ana.Perez@Example.com";
    private static final String EMAIL_NORMALIZED = "ana.perez@example.com";
    private static final String PHONE = "+5491112345678";
    private static final String NOTE = "Primera visita";

    @Test
    void mapsPendingBookingToResponseWithUtcTimestampsAndAllClientFields() {
        Booking booking = pendingBooking();

        BookingResponse response = BookingMapper.toResponse(booking);

        assertThat(response.id()).isEqualTo(booking.getId());
        assertThat(response.startAt()).isEqualTo(START_AT);
        assertThat(response.endAt()).isEqualTo(START_AT.plus(SLOT_DURATION));
        assertThat(response.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(response.clientName()).isEqualTo(CLIENT_NAME);
        assertThat(response.email()).isEqualTo(EMAIL);
        assertThat(response.phone()).isEqualTo(PHONE);
        assertThat(response.note()).isEqualTo(NOTE);
        assertThat(response.expiresAt()).isEqualTo(NOW.plus(PENDING_EXPIRATION));
        assertThat(response.expiredAt()).isNull();
        assertThat(response.createdAt()).isEqualTo(NOW);
        assertThat(response.confirmedAt()).isNull();
        assertThat(response.cancelledAt()).isNull();
        assertThat(response.reprogrammedAt()).isNull();
        assertThat(response.previousStartAt()).isNull();
        assertThat(response.previousEndAt()).isNull();
    }

    @Test
    void mapsConfirmedBookingWithConfirmationTimestampAndPreservedExpiration() {
        Booking booking = pendingBooking();
        Instant confirmedAt = NOW.plus(Duration.ofMinutes(2));
        booking.confirm(confirmedAt);

        BookingResponse response = BookingMapper.toResponse(booking);

        assertThat(response.status()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(response.confirmedAt()).isEqualTo(confirmedAt);
        assertThat(response.expiresAt()).isEqualTo(NOW.plus(PENDING_EXPIRATION));
        assertThat(response.startAt()).isEqualTo(START_AT);
        assertThat(response.endAt()).isEqualTo(START_AT.plus(SLOT_DURATION));
        assertThat(response.clientName()).isEqualTo(CLIENT_NAME);
        assertThat(response.email()).isEqualTo(EMAIL);
        assertThat(response.phone()).isEqualTo(PHONE);
        assertThat(response.note()).isEqualTo(NOTE);
    }

    @Test
    void mapsRescheduledBookingWithPreviousSlotAndReprogrammedTimestamp() {
        Booking booking = pendingBooking();
        booking.confirm(NOW.plus(Duration.ofMinutes(1)));
        Instant newStart = START_AT.plus(Duration.ofHours(2));
        Instant newEnd = newStart.plus(SLOT_DURATION);
        Instant reprogrammedAt = NOW.plus(Duration.ofMinutes(4));
        booking.reschedule(newStart, newEnd, reprogrammedAt);

        BookingResponse response = BookingMapper.toResponse(booking);

        assertThat(response.status()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(response.startAt()).isEqualTo(newStart);
        assertThat(response.endAt()).isEqualTo(newEnd);
        assertThat(response.previousStartAt()).isEqualTo(START_AT);
        assertThat(response.previousEndAt()).isEqualTo(START_AT.plus(SLOT_DURATION));
        assertThat(response.reprogrammedAt()).isEqualTo(reprogrammedAt);
        assertThat(response.confirmedAt()).isEqualTo(NOW.plus(Duration.ofMinutes(1)));
        assertThat(response.clientName()).isEqualTo(CLIENT_NAME);
        assertThat(response.email()).isEqualTo(EMAIL);
    }

    @Test
    void mapsCancelledAndExpiredBookingsWithTheirManagementTimestamps() {
        Booking cancelled = pendingBooking();
        Instant cancelledAt = NOW.plus(Duration.ofMinutes(1));
        cancelled.cancel(cancelledAt);
        BookingResponse cancelledResponse = BookingMapper.toResponse(cancelled);

        assertThat(cancelledResponse.status()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(cancelledResponse.cancelledAt()).isEqualTo(cancelledAt);
        assertThat(cancelledResponse.expiredAt()).isNull();

        Booking expired = pendingBooking();
        Instant expiredAt = NOW.plus(PENDING_EXPIRATION);
        expired.expire(expiredAt);
        BookingResponse expiredResponse = BookingMapper.toResponse(expired);

        assertThat(expiredResponse.status()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expiredResponse.expiredAt()).isEqualTo(expiredAt);
        assertThat(expiredResponse.cancelledAt()).isNull();
        assertThat(expiredResponse.startAt()).isEqualTo(START_AT);
    }

    @Test
    void mapsOptionalClientFieldsAsNullWhenAbsent() {
        Booking booking = new Booking(
                resource(), START_AT, START_AT.plus(SLOT_DURATION),
                CLIENT_NAME, EMAIL, EMAIL_NORMALIZED, null, null,
                PENDING_EXPIRATION, NOW);

        BookingResponse response = BookingMapper.toResponse(booking);

        assertThat(response.phone()).isNull();
        assertThat(response.note()).isNull();
    }

    @Test
    void responseExposesOnlyTheAllowedFieldsAndOmitsInternalOrOvertimeFields() {
        assertThat(componentNames(BookingResponse.class))
                .containsExactly(
                        "id", "startAt", "endAt", "status", "clientName", "email", "phone", "note",
                        "expiresAt", "expiredAt", "createdAt", "confirmedAt", "cancelledAt",
                        "reprogrammedAt", "previousStartAt", "previousEndAt");
        assertThat(componentNames(BookingResponse.class))
                .doesNotContain("updatedAt", "resourceId", "version", "occupancyKey",
                        "pendingEmailKey", "emailNormalized");
    }

    @Test
    void availabilityResponsesExposeRangeAndSlotsWithoutOccupantData() {
        LocalDate from = LocalDate.parse("2026-12-20");
        LocalDate to = LocalDate.parse("2026-12-21");
        SlotAvailabilityResponse available = new SlotAvailabilityResponse(
                START_AT, START_AT.plus(SLOT_DURATION), true);
        SlotAvailabilityResponse occupied = new SlotAvailabilityResponse(
                START_AT.plus(Duration.ofHours(1)),
                START_AT.plus(Duration.ofHours(1)).plus(SLOT_DURATION),
                false);
        Resource resource = resource();
        AvailabilityResponse response = new AvailabilityResponse(
                resource.getId(), from, to, List.of(available, occupied));

        assertThat(componentNames(AvailabilityResponse.class))
                .containsExactly("resourceId", "from", "to", "slots");
        assertThat(response.resourceId()).isEqualTo(resource.getId());
        assertThat(response.from()).isEqualTo(from);
        assertThat(response.to()).isEqualTo(to);
        assertThat(response.slots()).containsExactly(available, occupied);

        assertThat(componentNames(SlotAvailabilityResponse.class))
                .containsExactly("startAt", "endAt", "available");
        assertThat(available.startAt()).isEqualTo(START_AT);
        assertThat(available.endAt()).isEqualTo(START_AT.plus(SLOT_DURATION));
        assertThat(available.available()).isTrue();
        assertThat(occupied.available()).isFalse();
        assertThat(componentNames(SlotAvailabilityResponse.class))
                .doesNotContain("bookingId", "clientName", "email", "status", "resourceId");
    }

    private static List<String> componentNames(Class<? extends Record> type) {
        return Arrays.stream(type.getRecordComponents())
                .map(RecordComponent::getName)
                .toList();
    }

    private static Booking pendingBooking() {
        return new Booking(
                resource(), START_AT, START_AT.plus(SLOT_DURATION),
                CLIENT_NAME, EMAIL, EMAIL_NORMALIZED, PHONE, NOTE,
                PENDING_EXPIRATION, NOW);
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
                30,
                0,
                List.of(new ScheduleWindow(DayOfWeek.SUNDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))),
                CREATED_AT);
    }
}
