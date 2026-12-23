package com.reservations.api.booking.domain;

import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingTest {

    private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Duration SLOT_DURATION = Duration.ofMinutes(30);
    private static final Duration PENDING_EXPIRATION = Duration.ofMinutes(5);
    private static final String CLIENT_NAME = "Ana Pérez";
    private static final String EMAIL = "Ana.Perez@Example.com";
    private static final String EMAIL_NORMALIZED = "ana.perez@example.com";
    private static final String PHONE = "+5491112345678";
    private static final String NOTE = "Primera visita";

    @Test
    void createsPendingBookingWithDerivedKeysAndUtcTimestamps() {
        Resource resource = resource();
        Instant startAt = NOW.plus(Duration.ofHours(1));
        Instant endAt = startAt.plus(SLOT_DURATION);

        Booking booking = new Booking(
                resource, startAt, endAt, CLIENT_NAME, EMAIL, EMAIL_NORMALIZED, PHONE, NOTE,
                PENDING_EXPIRATION, NOW);

        assertThat(booking.getId()).isNotNull();
        assertThat(booking.getResource()).isSameAs(resource);
        assertThat(booking.getStartAt()).isEqualTo(startAt);
        assertThat(booking.getEndAt()).isEqualTo(endAt);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(booking.getClientName()).isEqualTo(CLIENT_NAME);
        assertThat(booking.getEmail()).isEqualTo(EMAIL);
        assertThat(booking.getEmailNormalized()).isEqualTo(EMAIL_NORMALIZED);
        assertThat(booking.getPhone()).isEqualTo(PHONE);
        assertThat(booking.getNote()).isEqualTo(NOTE);
        assertThat(booking.getExpiresAt()).isEqualTo(NOW.plus(PENDING_EXPIRATION));
        assertThat(booking.getCreatedAt()).isEqualTo(NOW);
        assertThat(booking.getUpdatedAt()).isEqualTo(NOW);
        assertThat(booking.getExpiredAt()).isNull();
        assertThat(booking.getConfirmedAt()).isNull();
        assertThat(booking.getCancelledAt()).isNull();
        assertThat(booking.getReprogrammedAt()).isNull();
        assertThat(booking.getPreviousStartAt()).isNull();
        assertThat(booking.getPreviousEndAt()).isNull();
        assertThat(booking.getOccupancyKey())
                .isEqualTo(BookingKeys.occupancyKey(resource.getId(), startAt));
        assertThat(booking.getPendingEmailKey()).isEqualTo(EMAIL_NORMALIZED);
    }

    @Test
    void allowsOptionalClientFieldsToBeNull() {
        Booking booking = booking(NOW.plus(Duration.ofHours(1)), PENDING_EXPIRATION, NOW, null, null);

        assertThat(booking.getPhone()).isNull();
        assertThat(booking.getNote()).isNull();
    }

    @Test
    void capsExpirationAtSlotStartWhenConfiguredDurationIsLonger() {
        Instant startAt = NOW.plus(Duration.ofMinutes(2));

        Booking booking = booking(startAt, PENDING_EXPIRATION, NOW, PHONE, NOTE);

        assertThat(booking.getExpiresAt()).isEqualTo(startAt);
    }

    @Test
    void keepsConfiguredExpirationWhenItFinishesBeforeSlotStart() {
        Instant startAt = NOW.plus(Duration.ofHours(1));

        Booking booking = booking(startAt, PENDING_EXPIRATION, NOW, PHONE, NOTE);

        assertThat(booking.getExpiresAt()).isEqualTo(NOW.plus(PENDING_EXPIRATION));
    }

    @Test
    void rejectsCreationWithNonPositiveEndOrExpiration() {
        Resource resource = resource();
        Instant startAt = NOW.plus(Duration.ofHours(1));

        assertThatThrownBy(() -> new Booking(
                resource, startAt, startAt, CLIENT_NAME, EMAIL, EMAIL_NORMALIZED, null, null,
                PENDING_EXPIRATION, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Booking(
                resource, startAt, startAt.minusSeconds(1), CLIENT_NAME, EMAIL, EMAIL_NORMALIZED, null, null,
                PENDING_EXPIRATION, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Booking(
                resource, startAt, startAt.plus(SLOT_DURATION), CLIENT_NAME, EMAIL, EMAIL_NORMALIZED, null, null,
                Duration.ZERO, NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Booking(
                resource, startAt, startAt.plus(SLOT_DURATION), CLIENT_NAME, EMAIL, EMAIL_NORMALIZED, null, null,
                Duration.ofMinutes(-1), NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void confirmMovesPendingToConfirmedAndReleasesPendingEmailKey() {
        Instant startAt = NOW.plus(Duration.ofHours(1));
        Booking booking = booking(startAt, PENDING_EXPIRATION, NOW, PHONE, NOTE);
        Resource originalResource = booking.getResource();
        String occupancyKey = booking.getOccupancyKey();
        Instant expiresAt = booking.getExpiresAt();
        Instant confirmedAt = NOW.plus(Duration.ofMinutes(2));

        booking.confirm(confirmedAt);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.getConfirmedAt()).isEqualTo(confirmedAt);
        assertThat(booking.getUpdatedAt()).isEqualTo(confirmedAt);
        assertThat(booking.getPendingEmailKey()).isEqualTo(BookingKeys.terminalKey(booking.getId()));
        assertThat(booking.getOccupancyKey()).isEqualTo(occupancyKey);
        assertThat(booking.getStartAt()).isEqualTo(startAt);
        assertThat(booking.getEndAt()).isEqualTo(startAt.plus(SLOT_DURATION));
        assertThat(booking.getExpiresAt()).isEqualTo(expiresAt);
        assertThat(booking.getResource()).isSameAs(originalResource);
        assertThat(booking.getClientName()).isEqualTo(CLIENT_NAME);
        assertThat(booking.getEmail()).isEqualTo(EMAIL);
        assertThat(booking.getEmailNormalized()).isEqualTo(EMAIL_NORMALIZED);
        assertThat(booking.getPhone()).isEqualTo(PHONE);
        assertThat(booking.getNote()).isEqualTo(NOTE);
    }

    @Test
    void confirmRejectsNonPendingStates() {
        Booking confirmed = booking(NOW.plus(Duration.ofHours(1)), PENDING_EXPIRATION, NOW, null, null);
        confirmed.confirm(NOW.plusSeconds(1));
        Booking cancelled = booking(NOW.plus(Duration.ofHours(2)), PENDING_EXPIRATION, NOW, null, null);
        cancelled.cancel(NOW.plusSeconds(1));
        Booking expired = booking(NOW.plus(Duration.ofHours(3)), PENDING_EXPIRATION, NOW, null, null);
        expired.expire(NOW.plusSeconds(1));

        assertThatThrownBy(() -> confirmed.confirm(NOW.plusSeconds(2)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cancelled.confirm(NOW.plusSeconds(2)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> expired.confirm(NOW.plusSeconds(2)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cancelMovesPendingBookingToCancelledAndReleasesKeys() {
        Instant startAt = NOW.plus(Duration.ofHours(1));
        Booking booking = booking(startAt, PENDING_EXPIRATION, NOW, PHONE, NOTE);
        Instant cancelledAt = NOW.plus(Duration.ofMinutes(1));

        booking.cancel(cancelledAt);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.getCancelledAt()).isEqualTo(cancelledAt);
        assertThat(booking.getUpdatedAt()).isEqualTo(cancelledAt);
        assertThat(booking.getOccupancyKey()).isEqualTo(BookingKeys.terminalKey(booking.getId()));
        assertThat(booking.getPendingEmailKey()).isEqualTo(BookingKeys.terminalKey(booking.getId()));
        assertThat(booking.getStartAt()).isEqualTo(startAt);
        assertThat(booking.getEndAt()).isEqualTo(startAt.plus(SLOT_DURATION));
        assertThat(booking.getClientName()).isEqualTo(CLIENT_NAME);
        assertThat(booking.getEmail()).isEqualTo(EMAIL);
        assertThat(booking.getEmailNormalized()).isEqualTo(EMAIL_NORMALIZED);
        assertThat(booking.getPhone()).isEqualTo(PHONE);
        assertThat(booking.getNote()).isEqualTo(NOTE);
    }

    @Test
    void cancelMovesConfirmedBookingToCancelledAndReleasesOccupancyKey() {
        Booking booking = booking(NOW.plus(Duration.ofHours(1)), PENDING_EXPIRATION, NOW, null, null);
        booking.confirm(NOW.plusSeconds(1));
        Instant cancelledAt = NOW.plus(Duration.ofMinutes(1));

        booking.cancel(cancelledAt);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(booking.getCancelledAt()).isEqualTo(cancelledAt);
        assertThat(booking.getConfirmedAt()).isEqualTo(NOW.plusSeconds(1));
        assertThat(booking.getOccupancyKey()).isEqualTo(BookingKeys.terminalKey(booking.getId()));
        assertThat(booking.getPendingEmailKey()).isEqualTo(BookingKeys.terminalKey(booking.getId()));
    }

    @Test
    void cancelRejectsTerminalStates() {
        Booking cancelled = booking(NOW.plus(Duration.ofHours(1)), PENDING_EXPIRATION, NOW, null, null);
        cancelled.cancel(NOW.plusSeconds(1));
        Booking expired = booking(NOW.plus(Duration.ofHours(2)), PENDING_EXPIRATION, NOW, null, null);
        expired.expire(NOW.plusSeconds(1));

        assertThatThrownBy(() -> cancelled.cancel(NOW.plusSeconds(2)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> expired.cancel(NOW.plusSeconds(2)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void expireMovesPendingBookingToExpiredAndReleasesKeys() {
        Instant startAt = NOW.plus(Duration.ofHours(1));
        Booking booking = booking(startAt, PENDING_EXPIRATION, NOW, PHONE, NOTE);
        Instant expiredAt = NOW.plus(Duration.ofHours(2));

        booking.expire(expiredAt);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(booking.getExpiredAt()).isEqualTo(expiredAt);
        assertThat(booking.getUpdatedAt()).isEqualTo(expiredAt);
        assertThat(booking.getOccupancyKey()).isEqualTo(BookingKeys.terminalKey(booking.getId()));
        assertThat(booking.getPendingEmailKey()).isEqualTo(BookingKeys.terminalKey(booking.getId()));
        assertThat(booking.getStartAt()).isEqualTo(startAt);
        assertThat(booking.getClientName()).isEqualTo(CLIENT_NAME);
        assertThat(booking.getEmail()).isEqualTo(EMAIL);
        assertThat(booking.getPhone()).isEqualTo(PHONE);
        assertThat(booking.getNote()).isEqualTo(NOTE);
    }

    @Test
    void expireRejectsNonPendingStates() {
        Booking confirmed = booking(NOW.plus(Duration.ofHours(1)), PENDING_EXPIRATION, NOW, null, null);
        confirmed.confirm(NOW.plusSeconds(1));
        Booking cancelled = booking(NOW.plus(Duration.ofHours(2)), PENDING_EXPIRATION, NOW, null, null);
        cancelled.cancel(NOW.plusSeconds(1));
        Booking expired = booking(NOW.plus(Duration.ofHours(3)), PENDING_EXPIRATION, NOW, null, null);
        expired.expire(NOW.plusSeconds(1));

        assertThatThrownBy(() -> confirmed.expire(NOW.plusSeconds(2)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cancelled.expire(NOW.plusSeconds(2)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> expired.expire(NOW.plusSeconds(2)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rescheduleMovesConfirmedBookingAndKeepsOnlyLastPreviousSlot() {
        Instant originalStart = NOW.plus(Duration.ofHours(1));
        Booking booking = booking(originalStart, PENDING_EXPIRATION, NOW, PHONE, NOTE);
        Resource resource = booking.getResource();
        booking.confirm(NOW.plus(Duration.ofMinutes(1)));
        String terminalPendingKey = booking.getPendingEmailKey();
        Instant expiresAt = booking.getExpiresAt();
        Instant firstNewStart = NOW.plus(Duration.ofHours(3));
        Instant firstNewEnd = firstNewStart.plus(SLOT_DURATION);
        Instant firstRescheduledAt = NOW.plus(Duration.ofMinutes(5));

        booking.reschedule(firstNewStart, firstNewEnd, firstRescheduledAt);

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.getStartAt()).isEqualTo(firstNewStart);
        assertThat(booking.getEndAt()).isEqualTo(firstNewEnd);
        assertThat(booking.getPreviousStartAt()).isEqualTo(originalStart);
        assertThat(booking.getPreviousEndAt()).isEqualTo(originalStart.plus(SLOT_DURATION));
        assertThat(booking.getReprogrammedAt()).isEqualTo(firstRescheduledAt);
        assertThat(booking.getUpdatedAt()).isEqualTo(firstRescheduledAt);
        assertThat(booking.getOccupancyKey())
                .isEqualTo(BookingKeys.occupancyKey(resource.getId(), firstNewStart));
        assertThat(booking.getPendingEmailKey()).isEqualTo(terminalPendingKey);
        assertThat(booking.getExpiresAt()).isEqualTo(expiresAt);
        assertThat(booking.getClientName()).isEqualTo(CLIENT_NAME);
        assertThat(booking.getEmail()).isEqualTo(EMAIL);
        assertThat(booking.getEmailNormalized()).isEqualTo(EMAIL_NORMALIZED);
        assertThat(booking.getPhone()).isEqualTo(PHONE);
        assertThat(booking.getNote()).isEqualTo(NOTE);

        Instant secondNewStart = NOW.plus(Duration.ofHours(5));
        Instant secondNewEnd = secondNewStart.plus(SLOT_DURATION);
        Instant secondRescheduledAt = NOW.plus(Duration.ofMinutes(10));

        booking.reschedule(secondNewStart, secondNewEnd, secondRescheduledAt);

        assertThat(booking.getStartAt()).isEqualTo(secondNewStart);
        assertThat(booking.getEndAt()).isEqualTo(secondNewEnd);
        assertThat(booking.getPreviousStartAt()).isEqualTo(firstNewStart);
        assertThat(booking.getPreviousEndAt()).isEqualTo(firstNewEnd);
        assertThat(booking.getReprogrammedAt()).isEqualTo(secondRescheduledAt);
        assertThat(booking.getUpdatedAt()).isEqualTo(secondRescheduledAt);
        assertThat(booking.getOccupancyKey())
                .isEqualTo(BookingKeys.occupancyKey(resource.getId(), secondNewStart));
    }

    @Test
    void rescheduleRejectsNonConfirmedStates() {
        Instant newStart = NOW.plus(Duration.ofHours(4));
        Instant newEnd = newStart.plus(SLOT_DURATION);
        Booking pending = booking(NOW.plus(Duration.ofHours(1)), PENDING_EXPIRATION, NOW, null, null);
        Booking cancelled = booking(NOW.plus(Duration.ofHours(2)), PENDING_EXPIRATION, NOW, null, null);
        cancelled.cancel(NOW.plusSeconds(1));
        Booking expired = booking(NOW.plus(Duration.ofHours(3)), PENDING_EXPIRATION, NOW, null, null);
        expired.expire(NOW.plusSeconds(1));

        Instant transitionAt = NOW.plus(Duration.ofMinutes(1));
        assertThatThrownBy(() -> pending.reschedule(newStart, newEnd, transitionAt))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cancelled.reschedule(newStart, newEnd, transitionAt))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> expired.reschedule(newStart, newEnd, transitionAt))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rescheduleRejectsNewSlotThatDoesNotEndAfterItStarts() {
        Booking booking = booking(NOW.plus(Duration.ofHours(1)), PENDING_EXPIRATION, NOW, null, null);
        booking.confirm(NOW.plusSeconds(1));
        Instant newStart = NOW.plus(Duration.ofHours(3));

        Instant rescheduledAt = NOW.plus(Duration.ofMinutes(1));
        assertThatThrownBy(() -> booking.reschedule(newStart, newStart, rescheduledAt))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> booking.reschedule(newStart, newStart.minusSeconds(1), rescheduledAt))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void statusPredicatesClassifyActiveAndTerminalStates() {
        assertThat(BookingStatus.PENDING.isActive()).isTrue();
        assertThat(BookingStatus.PENDING.isTerminal()).isFalse();
        assertThat(BookingStatus.CONFIRMED.isActive()).isTrue();
        assertThat(BookingStatus.CONFIRMED.isTerminal()).isFalse();
        assertThat(BookingStatus.CANCELLED.isActive()).isFalse();
        assertThat(BookingStatus.CANCELLED.isTerminal()).isTrue();
        assertThat(BookingStatus.EXPIRED.isActive()).isFalse();
        assertThat(BookingStatus.EXPIRED.isTerminal()).isTrue();
        assertThat(BookingStatus.PENDING.blocksDeactivation()).isTrue();
        assertThat(BookingStatus.CONFIRMED.blocksDeactivation()).isTrue();
        assertThat(BookingStatus.CANCELLED.blocksDeactivation()).isFalse();
        assertThat(BookingStatus.EXPIRED.blocksDeactivation()).isFalse();
    }

    private Booking booking(
            Instant startAt,
            Duration pendingExpiration,
            Instant now,
            String phone,
            String note) {
        return new Booking(
                resource(),
                startAt,
                startAt.plus(SLOT_DURATION),
                CLIENT_NAME,
                EMAIL,
                EMAIL_NORMALIZED,
                phone,
                note,
                pendingExpiration,
                now);
    }

    private static Resource resource() {
        return new Resource(
                "Cancha 1",
                "cancha 1",
                ResourceType.COURT,
                10,
                null,
                null,
                "UTC",
                30,
                0,
                List.of(new ScheduleWindow(DayOfWeek.SATURDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))),
                CREATED_AT);
    }
}
