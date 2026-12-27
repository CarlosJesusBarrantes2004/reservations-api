package com.reservations.api.booking.repository;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingEvent;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import com.reservations.api.resource.repository.ResourceRepository;
import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.jdbc.core.JdbcTemplate;

import jakarta.persistence.Column;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class BookingEventRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Duration SLOT_DURATION = Duration.ofMinutes(30);
    private static final Duration PENDING_EXPIRATION = Duration.ofMinutes(5);
    private static final Duration TIMESTAMP_TOLERANCE = Duration.ofNanos(1_000);

    @Autowired
    private BookingEventRepository bookingEventRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void assignsIncreasingIdentityIdsAndPersistsUtcTimestampsAndSnapshots() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);
        Instant startAt = Instant.parse("2026-12-19T14:00:00Z");
        Instant endAt = Instant.parse("2026-12-19T14:30:30Z");
        Instant firstOccurredAt = Instant.parse("2026-12-19T12:00:00.123456Z");
        Instant secondOccurredAt = Instant.parse("2026-12-19T12:05:00.654321Z");

        BookingEvent first = bookingEventRepository.save(event(
                booking, resource, BookingEventType.CREATED, firstOccurredAt,
                null, BookingStatus.PENDING, startAt, endAt, null, null));
        BookingEvent second = bookingEventRepository.save(event(
                booking, resource, BookingEventType.CONFIRMED, secondOccurredAt,
                BookingStatus.PENDING, BookingStatus.CONFIRMED, startAt, endAt, null, null));

        assertThat(first.getId()).isNotNull();
        assertThat(second.getId()).isNotNull();
        assertThat(second.getId()).isGreaterThan(first.getId());

        List<BookingEvent> events = bookingEventRepository
                .findByBookingIdOrderByOccurredAtAscIdAsc(booking.getId());
        assertThat(events).hasSize(2);
        BookingEvent created = events.get(0);
        assertThat(created.getEventType()).isEqualTo(BookingEventType.CREATED);
        assertThat(created.getFromStatus()).isNull();
        assertThat(created.getToStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(created.getBooking().getId()).isEqualTo(booking.getId());
        assertThat(created.getResourceId()).isEqualTo(resource.getId());
        assertCloseTo(created.getOccurredAt(), firstOccurredAt);
        assertCloseTo(created.getStartAt(), startAt);
        assertCloseTo(created.getEndAt(), endAt);
        assertThat(created.getPreviousStartAt()).isNull();
        assertThat(created.getPreviousEndAt()).isNull();

        BookingEvent confirmed = events.get(1);
        assertThat(confirmed.getEventType()).isEqualTo(BookingEventType.CONFIRMED);
        assertThat(confirmed.getFromStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(confirmed.getToStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertCloseTo(confirmed.getOccurredAt(), secondOccurredAt);
    }

    @Test
    void ordersEventsByOccurredAtThenByIdForTimestampTiesWithoutMixingBookings() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.CONFIRMED);
        Booking otherBooking = persistBooking(resource, NOW.plus(Duration.ofHours(2)), BookingStatus.PENDING);
        Instant startAt = NOW.plus(Duration.ofHours(3));
        Instant endAt = startAt.plus(SLOT_DURATION);
        Instant earlier = NOW.plusSeconds(10);
        Instant later = NOW.plusSeconds(20);

        // Inserted first but with the later timestamp so it must sort last.
        BookingEvent laterEvent = bookingEventRepository.save(event(
                booking, resource, BookingEventType.CONFIRMED, later,
                BookingStatus.PENDING, BookingStatus.CONFIRMED, startAt, endAt, null, null));
        BookingEvent tieFirst = bookingEventRepository.save(event(
                booking, resource, BookingEventType.CREATED, earlier,
                null, BookingStatus.PENDING, startAt, endAt, null, null));
        BookingEvent tieSecond = bookingEventRepository.save(event(
                booking, resource, BookingEventType.CANCELLED, earlier,
                BookingStatus.CONFIRMED, BookingStatus.CANCELLED, startAt, endAt, null, null));
        bookingEventRepository.save(event(
                otherBooking, resource, BookingEventType.CREATED, NOW,
                null, BookingStatus.PENDING, startAt, endAt, null, null));

        List<BookingEvent> events = bookingEventRepository
                .findByBookingIdOrderByOccurredAtAscIdAsc(booking.getId());

        assertThat(events).extracting(BookingEvent::getId)
                .containsExactly(tieFirst.getId(), tieSecond.getId(), laterEvent.getId());
        assertThat(bookingEventRepository
                .findByBookingIdOrderByOccurredAtAscIdAsc(booking.getId()))
                .extracting(BookingEvent::getId)
                .containsExactlyElementsOf(events.stream().map(BookingEvent::getId).toList());
    }

    @Test
    void keepsEventsAfterBookingStateTransitions() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);
        Instant startAt = NOW.plus(Duration.ofHours(2));
        BookingEvent event = bookingEventRepository.save(event(
                booking, resource, BookingEventType.CREATED, NOW,
                null, BookingStatus.PENDING, startAt, startAt.plus(SLOT_DURATION), null, null));

        booking.confirm(NOW.plusSeconds(1));
        bookingRepository.saveAndFlush(booking);

        assertThat(bookingEventRepository
                .findByBookingIdOrderByOccurredAtAscIdAsc(booking.getId()))
                .extracting(BookingEvent::getId)
                .containsExactly(event.getId());
    }

    @Test
    void rejectsEventForMissingBookingWithForeignKey() {
        Instant startAt = NOW.plus(Duration.ofHours(1));

        assertThatThrownBy(() -> jdbcTemplate.update("""
                insert into booking_events
                    (booking_id, resource_id, event_type, occurred_at, from_status, to_status,
                     start_at, end_at)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), UUID.randomUUID(), "CREATED", Timestamp.from(NOW),
                null, "PENDING", Timestamp.from(startAt), Timestamp.from(startAt.plus(SLOT_DURATION))))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*fk_booking_events_booking.*");
    }

    @Test
    void enforcesEventTypeCheck() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);
        BookingEvent event = persistCreatedEvent(booking, resource);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "update booking_events set event_type = 'UNKNOWN' where id = ?", event.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*(ck_booking_events_event_type|not permitted).*");
    }

    @Test
    void enforcesFromStatusAndToStatusChecks() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);
        BookingEvent event = persistCreatedEvent(booking, resource);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "update booking_events set from_status = 'UNKNOWN' where id = ?", event.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*(ck_booking_events_from_status|not permitted).*");
        assertThatThrownBy(() -> jdbcTemplate.update(
                "update booking_events set to_status = 'UNKNOWN' where id = ?", event.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*(ck_booking_events_to_status|not permitted).*");
    }

    @Test
    void enforcesTransitionCheckForEveryEventType() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);
        Instant startAt = NOW.plus(Duration.ofHours(2));
        Instant endAt = startAt.plus(SLOT_DURATION);

        assertTransitionRejected(booking, resource, BookingEventType.CREATED,
                BookingStatus.PENDING, BookingStatus.PENDING, startAt, endAt, null, null);
        assertTransitionRejected(booking, resource, BookingEventType.CONFIRMED,
                null, BookingStatus.CONFIRMED, startAt, endAt, null, null);
        assertTransitionRejected(booking, resource, BookingEventType.CONFIRMED,
                BookingStatus.CONFIRMED, BookingStatus.CONFIRMED, startAt, endAt, null, null);
        assertTransitionRejected(booking, resource, BookingEventType.CANCELLED,
                BookingStatus.EXPIRED, BookingStatus.CANCELLED, startAt, endAt, null, null);
        assertTransitionRejected(booking, resource, BookingEventType.CANCELLED,
                BookingStatus.PENDING, BookingStatus.CONFIRMED, startAt, endAt, null, null);
        assertTransitionRejected(booking, resource, BookingEventType.RESCHEDULED,
                BookingStatus.PENDING, BookingStatus.CONFIRMED, startAt, endAt,
                startAt, endAt);
        assertTransitionRejected(booking, resource, BookingEventType.EXPIRED,
                BookingStatus.PENDING, BookingStatus.CANCELLED, startAt, endAt, null, null);
    }

    @Test
    void enforcesRescheduleSlotChecks() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.CONFIRMED);
        Instant startAt = NOW.plus(Duration.ofHours(2));
        Instant endAt = startAt.plus(SLOT_DURATION);

        // RESCHEDULED without previous slot.
        assertThatThrownBy(() -> bookingEventRepository.save(event(
                booking, resource, BookingEventType.RESCHEDULED, NOW,
                BookingStatus.CONFIRMED, BookingStatus.CONFIRMED, startAt, endAt, null, null)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_booking_events_reschedule_slots.*");

        // RESCHEDULED with previous end not after previous start.
        assertThatThrownBy(() -> bookingEventRepository.save(event(
                booking, resource, BookingEventType.RESCHEDULED, NOW,
                BookingStatus.CONFIRMED, BookingStatus.CONFIRMED, startAt, endAt, endAt, startAt)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_booking_events_reschedule_slots.*");

        // RESCHEDULED with only one previous bound present.
        assertThatThrownBy(() -> bookingEventRepository.save(event(
                booking, resource, BookingEventType.RESCHEDULED, NOW,
                BookingStatus.CONFIRMED, BookingStatus.CONFIRMED, startAt, endAt, startAt, null)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_booking_events_reschedule_slots.*");

        // Non-rescheduled event carrying previous slot snapshots.
        assertThatThrownBy(() -> bookingEventRepository.save(event(
                booking, resource, BookingEventType.CONFIRMED, NOW,
                BookingStatus.PENDING, BookingStatus.CONFIRMED, startAt, endAt, startAt, endAt)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_booking_events_reschedule_slots.*");

        // Valid rescheduled event with both previous bounds.
        BookingEvent valid = bookingEventRepository.save(event(
                booking, resource, BookingEventType.RESCHEDULED, NOW,
                BookingStatus.CONFIRMED, BookingStatus.CONFIRMED, startAt, endAt,
                startAt.minus(Duration.ofHours(1)), startAt.minus(Duration.ofMinutes(30))));
        assertThat(valid.getId()).isNotNull();
    }

    @Test
    void enforcesSlotOrderCheck() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Booking booking = persistBooking(resource, NOW.plus(Duration.ofHours(1)), BookingStatus.PENDING);
        BookingEvent event = persistCreatedEvent(booking, resource);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "update booking_events set end_at = start_at where id = ?", event.getId()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_booking_events_slot_order.*");
    }

    @Test
    void exposesOnlyImmutableRepositoryOperationsAndNoSetters() {
        assertThat(BookingEvent.class.isAnnotationPresent(Immutable.class)).isTrue();
        assertThat(Arrays.stream(BookingEvent.class.getDeclaredMethods()).map(Method::getName))
                .noneMatch(name -> name.startsWith("set")
                        || name.startsWith("delete")
                        || name.startsWith("remove")
                        || name.startsWith("update"));
        for (Field field : BookingEvent.class.getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null) {
                assertThat(column.updatable()).as("column %s updatable", field.getName()).isFalse();
            }
        }
        assertThat(Arrays.stream(BookingEventRepository.class.getDeclaredMethods())
                .map(Method::getName))
                .containsExactlyInAnyOrder(
                        "save", "findByBookingIdOrderByOccurredAtAscIdAsc");
        assertThat(JpaRepository.class.isAssignableFrom(BookingEventRepository.class)).isFalse();
        assertThat(CrudRepository.class.isAssignableFrom(BookingEventRepository.class)).isFalse();
    }

    private void assertTransitionRejected(
            Booking booking,
            Resource resource,
            BookingEventType eventType,
            BookingStatus fromStatus,
            BookingStatus toStatus,
            Instant startAt,
            Instant endAt,
            Instant previousStartAt,
            Instant previousEndAt) {
        assertThatThrownBy(() -> bookingEventRepository.save(event(
                booking, resource, eventType, NOW, fromStatus, toStatus,
                startAt, endAt, previousStartAt, previousEndAt)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?is).*ck_booking_events_transition.*");
    }

    private BookingEvent persistCreatedEvent(Booking booking, Resource resource) {
        Instant startAt = NOW.plus(Duration.ofHours(2));
        return bookingEventRepository.save(event(
                booking, resource, BookingEventType.CREATED, NOW,
                null, BookingStatus.PENDING, startAt, startAt.plus(SLOT_DURATION), null, null));
    }

    private BookingEvent event(
            Booking booking,
            Resource resource,
            BookingEventType eventType,
            Instant occurredAt,
            BookingStatus fromStatus,
            BookingStatus toStatus,
            Instant startAt,
            Instant endAt,
            Instant previousStartAt,
            Instant previousEndAt) {
        return new BookingEvent(
                booking,
                resource.getId(),
                eventType,
                occurredAt,
                fromStatus,
                toStatus,
                startAt,
                endAt,
                previousStartAt,
                previousEndAt);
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
        Booking booking = new Booking(
                resource,
                startAt,
                startAt.plus(SLOT_DURATION),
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

    private static void assertCloseTo(Instant actual, Instant expected) {
        assertThat(actual).isNotNull();
        Duration difference = Duration.between(expected, actual).abs();
        assertThat(difference).isLessThanOrEqualTo(TIMESTAMP_TOLERANCE);
    }
}
