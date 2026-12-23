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

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class BookingRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final List<BookingStatus> BLOCKING_STATUSES =
            List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private ResourceRepository resourceRepository;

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
    void treatsBookingStartingExactlyAtNowAsFuture() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        persistBooking(resource, NOW, BookingStatus.CONFIRMED);

        assertThat(bookingRepository.existsBlockingFuture(resource.getId(), BLOCKING_STATUSES, NOW))
                .isTrue();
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

    private Resource persistResource(String name, String nameNormalized) {
        Resource resource = new Resource(
                name, nameNormalized, ResourceType.COURT, 10, null, null, "UTC", 60, 10,
                List.of(new ScheduleWindow(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))),
                NOW);
        return resourceRepository.saveAndFlush(resource);
    }

    private void persistBooking(Resource resource, Instant startAt, BookingStatus status) {
        String email = "client-" + UUID.randomUUID() + "@example.com";
        Booking booking = new Booking(
                resource,
                startAt,
                startAt.plus(Duration.ofHours(1)),
                "Client",
                email,
                email,
                null,
                null,
                Duration.ofMinutes(5),
                NOW);
        if (status == BookingStatus.CONFIRMED) {
            booking.confirm(NOW);
        } else if (status == BookingStatus.CANCELLED) {
            booking.cancel(NOW);
        } else if (status == BookingStatus.EXPIRED) {
            booking.expire(NOW);
        }
        bookingRepository.saveAndFlush(booking);
    }
}
