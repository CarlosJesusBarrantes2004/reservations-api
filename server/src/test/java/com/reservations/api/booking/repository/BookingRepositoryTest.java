package com.reservations.api.booking.repository;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import com.reservations.api.resource.repository.ResourceRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class BookingRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Duration SLOT_DURATION = Duration.ofMinutes(30);
    private static final Duration PENDING_EXPIRATION = Duration.ofMinutes(5);
    private static final List<BookingStatus> BLOCKING_STATUSES =
            List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);
    private static final List<BookingStatus> ALL_STATUSES = List.of(BookingStatus.values());

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void returnsFalseWhenResourceHasNoBookings() {
        Resource resource = persistResource("Cancha 1", "cancha 1");

        assertThat(bookingRepository.existsBlockingFuture(resource.getId(), BLOCKING_STATUSES, NOW))
                .isFalse();
    }

    @Test
    void returnsTrueForFuturePendingBooking() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);

        assertThat(bookingRepository.existsBlockingFuture(resource.getId(), BLOCKING_STATUSES, NOW))
                .isTrue();
    }

    @Test
    void returnsTrueForFutureConfirmedBooking() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.CONFIRMED);

        assertThat(bookingRepository.existsBlockingFuture(resource.getId(), BLOCKING_STATUSES, NOW))
                .isTrue();
    }

    @Test
    void doesNotTreatBookingStartingExactlyAtNowAsFuture() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        persistBooking(resource, NOW, BookingStatus.CONFIRMED);

        assertThat(bookingRepository.existsBlockingFuture(resource.getId(), BLOCKING_STATUSES, NOW))
                .isFalse();
    }

    @Test
    void ignoresFutureCancelledAndExpiredBookings() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.CANCELLED);
        persistBooking(resource, NOW.plus(Duration.ofHours(2)), BookingStatus.EXPIRED);

        assertThat(bookingRepository.existsBlockingFuture(resource.getId(), BLOCKING_STATUSES, NOW))
                .isFalse();
    }

    @Test
    void ignoresPastPendingAndConfirmedBookings() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        persistBooking(resource, NOW.minus(Duration.ofHours(2)), BookingStatus.PENDING);
        persistBooking(resource, NOW.minus(Duration.ofHours(1)), BookingStatus.CONFIRMED);

        assertThat(bookingRepository.existsBlockingFuture(resource.getId(), BLOCKING_STATUSES, NOW))
                .isFalse();
    }

    @Test
    void ignoresFutureBookingsOfAnotherResource() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Resource other = persistResource("Cancha 2", "cancha 2");
        persistBooking(other, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);

        assertThat(bookingRepository.existsBlockingFuture(resource.getId(), BLOCKING_STATUSES, NOW))
                .isFalse();
    }

    @Test
    void findResourceIdByIdReturnsOnlyResourceIdAndEmptyForUnknownBooking() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);

        assertThat(bookingRepository.findResourceIdById(booking.getId()))
                .contains(resource.getId());
        assertThat(bookingRepository.findResourceIdById(UUID.randomUUID()))
                .isEmpty();
    }

    @Test
    void findByIdForUpdateReturnsBookingAndEmptyForUnknownId() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);

        assertThat(bookingRepository.findByIdForUpdate(booking.getId()))
                .isPresent()
                .get()
                .extracting(Booking::getId)
                .isEqualTo(booking.getId());
        assertThat(bookingRepository.findByIdForUpdate(UUID.randomUUID()))
                .isEmpty();
    }

    @Test
    void rejectsTwoActiveBookingsWithSameResourceAndStart() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Instant startAt = NOW.plus(Duration.ofHours(1));
        persistBooking(resource, startAt, BookingStatus.PENDING);

        Booking duplicate = new Booking(
                resource, startAt, startAt.plus(SLOT_DURATION), "Other",
                "other@example.com", "other@example.com", null, null,
                PENDING_EXPIRATION, NOW);

        assertThatThrownBy(() -> bookingRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ux_bookings_occupancy_key.*");
    }

    @Test
    void rejectsTwoPendingBookingsWithSameEmailEvenOnDifferentResources() {
        Resource first = persistResource("Cancha 1", "cancha 1");
        Resource second = persistResource("Cancha 2", "cancha 2");
        String email = "ana@example.com";
        Instant startAt = NOW.plus(Duration.ofHours(1));
        persistBooking(first, startAt, SLOT_DURATION, email, BookingStatus.PENDING);

        Booking duplicate = new Booking(
                second, startAt.plus(Duration.ofHours(1)), startAt.plus(Duration.ofHours(1)).plus(SLOT_DURATION),
                "Ana", email, email, null, null, PENDING_EXPIRATION, NOW);

        assertThatThrownBy(() -> bookingRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ux_bookings_pending_email_key.*");
    }

    @Test
    void allowsTerminalBookingsToRepeatResourceStartAndEmail() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Instant startAt = NOW.plus(Duration.ofHours(1));
        String email = "ana@example.com";

        Booking cancelled = persistBooking(
                resource, startAt, SLOT_DURATION, email, BookingStatus.CANCELLED);
        Booking expired = persistBooking(
                resource, startAt, SLOT_DURATION, email, BookingStatus.EXPIRED);
        Booking pendingAgain = persistBooking(
                resource, startAt, SLOT_DURATION, email, BookingStatus.PENDING);

        assertThat(cancelled.getOccupancyKey()).startsWith("#");
        assertThat(expired.getOccupancyKey()).startsWith("#");
        assertThat(pendingAgain.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(bookingRepository.findById(cancelled.getId())).isPresent();
        assertThat(bookingRepository.findById(expired.getId())).isPresent();
    }

    @Test
    void enforcesEndAfterStartCheck() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "update bookings set end_at = start_at where id = ?", booking.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_bookings_end_after_start.*");
    }

    @Test
    void enforcesStatusCheck() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);

        // H2 maps the enum column with its own domain check before the named table CHECK.
        assertThatThrownBy(() -> jdbcTemplate.update(
                "update bookings set status = 'UNKNOWN' where id = ?", booking.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*(ck_bookings_status|not permitted).*");
    }

    @Test
    void enforcesPendingRequiresExpirationCheck() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "update bookings set expires_at = null where id = ?", booking.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_bookings_pending_requires_expiry.*");
    }

    @Test
    void enforcesExpirationNotAfterStartCheck() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Instant startAt = NOW.plus(Duration.ofHours(1));
        Booking booking = persistBooking(resource, startAt, BookingStatus.PENDING);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "update bookings set expires_at = ? where id = ?",
                Timestamp.from(startAt.plusSeconds(1)), booking.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_bookings_expiry_not_after_start.*");
    }

    @Test
    void enforcesTerminalOccupancyKeyCheck() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.CANCELLED);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "update bookings set occupancy_key = 'invalid-key' where id = ?", booking.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_bookings_terminal_keys.*");
    }

    @Test
    void enforcesNonPendingEmailKeyCheck() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.CONFIRMED);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "update bookings set pending_email_key = 'invalid-key' where id = ?", booking.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_bookings_pending_key.*");
    }

    @Test
    void findsOverlappingBookingsUsingHalfOpenIntervalsAndActiveStatuses() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Resource other = persistResource("Cancha 2", "cancha 2");
        Instant base = NOW.plus(Duration.ofHours(1));
        Booking active = persistBooking(resource, base, BookingStatus.CONFIRMED);
        persistBooking(resource, base.plus(Duration.ofHours(2)), BookingStatus.CANCELLED);
        persistBooking(resource, base.plus(Duration.ofHours(3)), BookingStatus.EXPIRED);
        persistBooking(other, base, BookingStatus.PENDING);

        // Booking occupies [base, base + 30m).
        assertThat(bookingRepository.findOverlappingByResource(
                resource.getId(), BLOCKING_STATUSES, base, base.plus(SLOT_DURATION)))
                .extracting(Booking::getId)
                .containsExactly(active.getId());
        assertThat(bookingRepository.findOverlappingByResource(
                resource.getId(), BLOCKING_STATUSES,
                base.plus(SLOT_DURATION), base.plus(Duration.ofHours(1))))
                .isEmpty();
        assertThat(bookingRepository.findOverlappingByResource(
                resource.getId(), BLOCKING_STATUSES,
                base.minus(Duration.ofHours(1)), base))
                .isEmpty();
        assertThat(bookingRepository.findOverlappingByResource(
                resource.getId(), BLOCKING_STATUSES,
                base.plus(Duration.ofMinutes(15)), base.plus(Duration.ofMinutes(45))))
                .extracting(Booking::getId)
                .containsExactly(active.getId());
    }

    @Test
    void findsAllStatusesInRangeOrderedByStartAndId() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Instant base = NOW.plus(Duration.ofHours(1));
        Instant rangeStart = base.minus(Duration.ofMinutes(30));
        Instant rangeEnd = base.plus(Duration.ofHours(4));

        Booking cancelledEarlier = persistBooking(resource, base, BookingStatus.CANCELLED);
        Booking expiredTie = persistBooking(resource, base, BookingStatus.EXPIRED);
        Booking pending = persistBooking(resource, base.plus(Duration.ofHours(1)), BookingStatus.PENDING);
        Booking confirmed = persistBooking(resource, base.plus(Duration.ofHours(2)), BookingStatus.CONFIRMED);
        persistBooking(resource, base.minus(Duration.ofHours(1)), BookingStatus.CANCELLED);
        persistBooking(resource, rangeEnd, BookingStatus.CANCELLED);

        List<Booking> result = bookingRepository.findOverlappingByResource(
                resource.getId(), ALL_STATUSES, rangeStart, rangeEnd);

        assertThat(result).extracting(Booking::getStartAt)
                .containsExactly(
                        base, base, base.plus(Duration.ofHours(1)), base.plus(Duration.ofHours(2)));
        assertThat(result.subList(0, 2)).extracting(Booking::getId)
                .containsExactlyInAnyOrder(cancelledEarlier.getId(), expiredTie.getId());
        assertThat(result).extracting(Booking::getId).containsExactly(
                result.get(0).getId(), result.get(1).getId(), pending.getId(), confirmed.getId());
        assertThat(bookingRepository.findOverlappingByResource(
                resource.getId(), ALL_STATUSES, rangeStart, rangeEnd))
                .extracting(Booking::getId)
                .containsExactlyElementsOf(result.stream().map(Booking::getId).toList());
        assertThat(result).extracting(Booking::getStatus)
                .containsExactlyInAnyOrder(
                        BookingStatus.CANCELLED, BookingStatus.EXPIRED,
                        BookingStatus.PENDING, BookingStatus.CONFIRMED);
    }

    @Test
    void existsOverlappingByResourceUsesActiveStatusesAndHalfOpenIntervals() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Instant base = NOW.plus(Duration.ofHours(1));
        Booking booking = persistBooking(resource, base, BookingStatus.PENDING);

        assertThat(bookingRepository.existsOverlappingByResource(
                resource.getId(), BLOCKING_STATUSES, base, base.plus(SLOT_DURATION)))
                .isTrue();
        assertThat(bookingRepository.existsOverlappingByResource(
                resource.getId(), BLOCKING_STATUSES,
                base.plus(Duration.ofMinutes(15)), base.plus(Duration.ofMinutes(45))))
                .isTrue();
        assertThat(bookingRepository.existsOverlappingByResource(
                resource.getId(), BLOCKING_STATUSES,
                base.plus(SLOT_DURATION), base.plus(Duration.ofHours(1))))
                .isFalse();
        assertThat(bookingRepository.existsOverlappingByResource(
                resource.getId(), BLOCKING_STATUSES,
                base.minus(Duration.ofHours(1)), base))
                .isFalse();

        booking.cancel(NOW.plusSeconds(1));
        bookingRepository.saveAndFlush(booking);

        assertThat(bookingRepository.existsOverlappingByResource(
                resource.getId(), BLOCKING_STATUSES, base, base.plus(SLOT_DURATION)))
                .isFalse();
    }

    @Test
    void existsOverlappingByResourceExcludingIdIgnoresOnlyTheExcludedBooking() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Instant firstStart = NOW.plus(Duration.ofHours(1));
        Instant secondStart = NOW.plus(Duration.ofHours(2));
        Booking first = persistBooking(resource, firstStart, BookingStatus.CONFIRMED);
        Booking second = persistBooking(resource, secondStart, BookingStatus.PENDING);

        assertThat(bookingRepository.existsOverlappingByResourceExcludingId(
                resource.getId(), BLOCKING_STATUSES,
                firstStart, firstStart.plus(SLOT_DURATION), first.getId()))
                .isFalse();
        assertThat(bookingRepository.existsOverlappingByResourceExcludingId(
                resource.getId(), BLOCKING_STATUSES,
                firstStart, firstStart.plus(SLOT_DURATION), second.getId()))
                .isTrue();
    }

    @Test
    void findsPendingBookingByNormalizedEmailAndStatus() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(
                resource, NOW.plus(Duration.ofHours(1)), SLOT_DURATION,
                "ana@example.com", BookingStatus.PENDING);

        assertThat(bookingRepository.existsByEmailNormalizedAndStatus(
                "ana@example.com", BookingStatus.PENDING))
                .isTrue();
        assertThat(bookingRepository.existsByEmailNormalizedAndStatus(
                "other@example.com", BookingStatus.PENDING))
                .isFalse();
        assertThat(bookingRepository.existsByEmailNormalizedAndStatus(
                "ana@example.com", BookingStatus.CONFIRMED))
                .isFalse();

        booking.confirm(NOW.plusSeconds(1));
        bookingRepository.saveAndFlush(booking);

        assertThat(bookingRepository.existsByEmailNormalizedAndStatus(
                "ana@example.com", BookingStatus.PENDING))
                .isFalse();
        assertThat(bookingRepository.existsByEmailNormalizedAndStatus(
                "ana@example.com", BookingStatus.CONFIRMED))
                .isTrue();
    }

    @Test
    void findsOnlyExpiredPendingBookingsForResourceAtBoundaryInclusive() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Resource other = persistResource("Cancha 2", "cancha 2");
        Instant startAt = NOW.plus(Duration.ofHours(2));
        Booking expiredPending = persistBooking(resource, startAt, BookingStatus.PENDING);
        Booking confirmed = persistBooking(
                resource, startAt.plus(Duration.ofHours(1)), BookingStatus.CONFIRMED);
        Booking alreadyExpired = persistBooking(
                resource, startAt.plus(Duration.ofHours(2)), BookingStatus.EXPIRED);
        persistBooking(other, startAt, BookingStatus.PENDING);
        Booking freshPending = new Booking(
                resource, startAt.plus(Duration.ofHours(3)),
                startAt.plus(Duration.ofHours(3)).plus(SLOT_DURATION), "Fresh",
                "fresh@example.com", "fresh@example.com", null, null,
                PENDING_EXPIRATION, NOW.plus(Duration.ofHours(1)));
        bookingRepository.saveAndFlush(freshPending);

        Instant expiresAt = expiredPending.getExpiresAt();
        assertThat(bookingRepository.findExpiredPendingByResourceForUpdate(
                resource.getId(), expiresAt.minusNanos(1)))
                .isEmpty();
        assertThat(bookingRepository.findExpiredPendingByResourceForUpdate(
                resource.getId(), expiresAt))
                .extracting(Booking::getId)
                .containsExactly(expiredPending.getId());
        assertThat(confirmed.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(alreadyExpired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
    }

    @Test
    void findsOnlyExpiredPendingBookingsForEmailAtBoundaryInclusive() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Resource other = persistResource("Cancha 2", "cancha 2");
        Instant startAt = NOW.plus(Duration.ofHours(2));
        String email = "ana@example.com";
        Booking pending = persistBooking(
                resource, startAt, SLOT_DURATION, email, BookingStatus.PENDING);
        persistBooking(other, startAt, SLOT_DURATION, "other@example.com", BookingStatus.PENDING);

        Instant expiresAt = pending.getExpiresAt();
        assertThat(bookingRepository.findExpiredPendingByEmailForUpdate(
                email, expiresAt.minusNanos(1)))
                .isEmpty();
        assertThat(bookingRepository.findExpiredPendingByEmailForUpdate(email, expiresAt))
                .extracting(Booking::getId)
                .containsExactly(pending.getId());
        assertThat(bookingRepository.findExpiredPendingByEmailForUpdate(
                "other@example.com", expiresAt.minusNanos(1)))
                .isEmpty();
    }

    private Resource persistResource(String name, String nameNormalized) {
        Resource resource = new Resource(
                name, nameNormalized, ResourceType.COURT, 10, null, null, "UTC", 60, 10,
                List.of(new ScheduleWindow(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))),
                NOW);
        return resourceRepository.saveAndFlush(resource);
    }

    private Booking persistBooking(Resource resource, Instant startAt, BookingStatus status) {
        String email = "client-" + UUID.randomUUID() + "@example.com";
        return persistBooking(resource, startAt, SLOT_DURATION, email, status);
    }

    private Booking persistBooking(
            Resource resource,
            Instant startAt,
            Duration duration,
            String email,
            BookingStatus status) {
        Booking booking = new Booking(
                resource,
                startAt,
                startAt.plus(duration),
                "Client",
                email,
                email.toLowerCase(),
                null,
                null,
                PENDING_EXPIRATION,
                NOW);
        if (status == BookingStatus.CONFIRMED) {
            booking.confirm(NOW.plusSeconds(1));
        } else if (status == BookingStatus.CANCELLED) {
            booking.cancel(NOW.plusSeconds(1));
        } else if (status == BookingStatus.EXPIRED) {
            booking.expire(NOW.plusSeconds(1));
        }
        return bookingRepository.saveAndFlush(booking);
    }
}
