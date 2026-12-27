package com.reservations.api.booking.service;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingEvent;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingKeys;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.notification.BookingNotification;
import com.reservations.api.booking.notification.BookingNotificationPort;
import com.reservations.api.booking.repository.BookingEventRepository;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.support.TestDatabaseCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@SpringBootTest
class PendingBookingExpirationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final Duration PENDING_EXPIRATION = Duration.ofMinutes(5);
    private static final Duration SLOT_DURATION = Duration.ofMinutes(30);

    @Autowired
    private PendingBookingExpirationService expirationService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingEventRepository bookingEventRepository;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private BookingNotificationPort notificationPort;

    @BeforeEach
    void cleanDatabase() {
        new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
        resourceRepository.deleteAll();
    }

    @Test
    void expireForResourceExpiresDuePendingBookingConservingHistoryAndReleasingKeys() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Resource otherResource = persistResource("Cancha 2", "cancha 2");
        Instant baseStart = NOW.plus(Duration.ofHours(2));
        Instant expirationTime = NOW.plus(PENDING_EXPIRATION);

        Booking due = persistPending(resource, baseStart, "ana@example.com", NOW);
        Booking otherResourcePending = persistPending(
                otherResource, baseStart, "luis@example.com", NOW);
        Booking confirmedWithElapsedExpiry = persistConfirmed(
                resource, baseStart.plus(Duration.ofHours(1)), "carla@example.com", NOW);
        Booking futurePending = persistPending(
                resource, baseStart.plus(Duration.ofHours(2)), "futuro@example.com",
                NOW.plus(Duration.ofMinutes(2)));
        Booking cancelled = persistCancelled(
                resource, baseStart.plus(Duration.ofHours(3)), "cancelada@example.com", NOW);

        expirationService.expireForResource(resource.getId(), expirationTime);

        Booking expired = reload(due);
        String terminalKey = BookingKeys.terminalKey(expired.getId());
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(expirationTime);
        assertThat(expired.getUpdatedAt()).isEqualTo(expirationTime);
        assertThat(expired.getOccupancyKey()).isEqualTo(terminalKey);
        assertThat(expired.getPendingEmailKey()).isEqualTo(terminalKey);
        assertThat(expired.getStartAt()).isEqualTo(baseStart);
        assertThat(expired.getEndAt()).isEqualTo(baseStart.plus(SLOT_DURATION));
        assertThat(expired.getCreatedAt()).isEqualTo(NOW);
        assertThat(expired.getExpiresAt()).isEqualTo(expirationTime);
        assertThat(expired.getClientName()).isEqualTo("Ana Pérez");
        assertThat(expired.getEmail()).isEqualTo("ana@example.com");
        assertThat(expired.getEmailNormalized()).isEqualTo("ana@example.com");
        assertThat(expired.getPhone()).isEqualTo("+5491112345678");
        assertThat(expired.getNote()).isEqualTo("Primera visita");

        Booking untouchedOtherPending = reload(otherResourcePending);
        assertThat(untouchedOtherPending.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(untouchedOtherPending.getExpiredAt()).isNull();
        assertThat(untouchedOtherPending.getPendingEmailKey()).isEqualTo("luis@example.com");

        Booking untouchedConfirmed = reload(confirmedWithElapsedExpiry);
        assertThat(untouchedConfirmed.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(untouchedConfirmed.getExpiredAt()).isNull();
        assertThat(untouchedConfirmed.getConfirmedAt()).isEqualTo(NOW.plusSeconds(30));
        assertThat(untouchedConfirmed.getExpiresAt()).isEqualTo(expirationTime);
        assertThat(untouchedConfirmed.getPendingEmailKey())
                .isEqualTo(BookingKeys.terminalKey(untouchedConfirmed.getId()));

        Booking untouchedFuture = reload(futurePending);
        assertThat(untouchedFuture.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(untouchedFuture.getExpiredAt()).isNull();
        assertThat(untouchedFuture.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(7)));

        Booking untouchedCancelled = reload(cancelled);
        assertThat(untouchedCancelled.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(untouchedCancelled.getExpiredAt()).isNull();
        assertThat(untouchedCancelled.getCancelledAt()).isEqualTo(NOW.plusSeconds(30));

        Booking replacement = persistPending(resource, baseStart, "ana@example.com", expirationTime);
        assertThat(replacement.getId()).isNotEqualTo(expired.getId());
        assertThat(replacement.getOccupancyKey())
                .isEqualTo(BookingKeys.occupancyKey(resource.getId(), baseStart));
        assertThat(replacement.getPendingEmailKey()).isEqualTo("ana@example.com");

        List<BookingEvent> dueEvents = eventsFor(expired.getId());
        assertThat(dueEvents).singleElement().satisfies(event -> {
            assertThat(event.getEventType()).isEqualTo(BookingEventType.EXPIRED);
            assertThat(event.getFromStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(event.getToStatus()).isEqualTo(BookingStatus.EXPIRED);
            assertThat(event.getOccurredAt()).isEqualTo(expirationTime);
            assertThat(event.getResourceId()).isEqualTo(resource.getId());
            assertThat(event.getStartAt()).isEqualTo(baseStart);
            assertThat(event.getEndAt()).isEqualTo(baseStart.plus(SLOT_DURATION));
            assertThat(event.getPreviousStartAt()).isNull();
            assertThat(event.getPreviousEndAt()).isNull();
        });
        assertThat(eventsFor(otherResourcePending.getId())).isEmpty();
        assertThat(eventsFor(confirmedWithElapsedExpiry.getId())).isEmpty();
        assertThat(eventsFor(futurePending.getId())).isEmpty();
        assertThat(eventsFor(cancelled.getId())).isEmpty();

        ArgumentCaptor<BookingNotification> notificationCaptor =
                ArgumentCaptor.forClass(BookingNotification.class);
        verify(notificationPort).notify(notificationCaptor.capture());
        verifyNoMoreInteractions(notificationPort);
        BookingNotification notification = notificationCaptor.getValue();
        assertThat(notification.eventType()).isEqualTo(BookingEventType.EXPIRED);
        assertThat(notification.bookingId()).isEqualTo(expired.getId());
        assertThat(notification.resourceId()).isEqualTo(resource.getId());
        assertThat(notification.fromStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(notification.toStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(notification.occurredAt()).isEqualTo(expirationTime);
        assertThat(notification.startAt()).isEqualTo(baseStart);
        assertThat(notification.endAt()).isEqualTo(baseStart.plus(SLOT_DURATION));
        assertThat(notification.previousStartAt()).isNull();
        assertThat(notification.previousEndAt()).isNull();
    }

    @Test
    void expireForEmailExpiresOnlyDuePendingBookingsOfThatEmailAndReleasesItsKey() {
        Resource firstResource = persistResource("Cancha 1", "cancha 1");
        Resource secondResource = persistResource("Cancha 2", "cancha 2");
        Instant baseStart = NOW.plus(Duration.ofHours(2));
        Instant expirationTime = NOW.plus(PENDING_EXPIRATION);

        Booking confirmedWithSameEmail = persistConfirmed(
                firstResource, baseStart, "ana@example.com", NOW);
        Booking due = persistPending(
                firstResource, baseStart.plus(Duration.ofHours(1)), "ana@example.com", NOW);
        Booking otherEmailPending = persistPending(
                secondResource, baseStart, "luis@example.com", NOW);

        expirationService.expireForEmail("ana@example.com", expirationTime);

        Booking expired = reload(due);
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(expirationTime);
        assertThat(expired.getOccupancyKey())
                .isEqualTo(BookingKeys.terminalKey(expired.getId()));
        assertThat(expired.getPendingEmailKey())
                .isEqualTo(BookingKeys.terminalKey(expired.getId()));

        Booking untouchedConfirmed = reload(confirmedWithSameEmail);
        assertThat(untouchedConfirmed.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(untouchedConfirmed.getExpiredAt()).isNull();

        Booking untouchedOther = reload(otherEmailPending);
        assertThat(untouchedOther.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(untouchedOther.getPendingEmailKey()).isEqualTo("luis@example.com");

        Booking replacement = persistPending(
                secondResource, baseStart.plus(Duration.ofHours(1)), "ana@example.com",
                expirationTime);
        assertThat(replacement.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(replacement.getPendingEmailKey()).isEqualTo("ana@example.com");

        assertThat(eventsFor(expired.getId())).singleElement().satisfies(event -> {
            assertThat(event.getEventType()).isEqualTo(BookingEventType.EXPIRED);
            assertThat(event.getFromStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(event.getToStatus()).isEqualTo(BookingStatus.EXPIRED);
            assertThat(event.getOccurredAt()).isEqualTo(expirationTime);
            assertThat(event.getResourceId()).isEqualTo(firstResource.getId());
        });
        assertThat(eventsFor(confirmedWithSameEmail.getId())).isEmpty();
        assertThat(eventsFor(otherEmailPending.getId())).isEmpty();

        ArgumentCaptor<BookingNotification> notificationCaptor =
                ArgumentCaptor.forClass(BookingNotification.class);
        verify(notificationPort).notify(notificationCaptor.capture());
        verifyNoMoreInteractions(notificationPort);
        assertThat(notificationCaptor.getValue().eventType())
                .isEqualTo(BookingEventType.EXPIRED);
        assertThat(notificationCaptor.getValue().bookingId()).isEqualTo(expired.getId());
        assertThat(notificationCaptor.getValue().occurredAt()).isEqualTo(expirationTime);
    }

    @Test
    void doesNotExpireBeforeBoundaryAndExpiresAtExactBoundary() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Instant baseStart = NOW.plus(Duration.ofHours(2));
        Booking pending = persistPending(resource, baseStart, "ana@example.com", NOW);
        Instant expiresAt = pending.getExpiresAt();
        Instant beforeBoundary = expiresAt.minusMillis(1);

        expirationService.expireForResource(resource.getId(), beforeBoundary);
        expirationService.expireForEmail("ana@example.com", beforeBoundary);

        Booking stillPending = reload(pending);
        assertThat(stillPending.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(stillPending.getExpiredAt()).isNull();
        assertThat(stillPending.getUpdatedAt()).isEqualTo(NOW);
        assertThat(stillPending.getPendingEmailKey()).isEqualTo("ana@example.com");
        assertThat(eventsFor(pending.getId())).isEmpty();
        verifyNoInteractions(notificationPort);

        expirationService.expireForResource(resource.getId(), expiresAt);

        Booking expired = reload(pending);
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(expiresAt);
        assertThat(expired.getUpdatedAt()).isEqualTo(expiresAt);

        assertThat(eventsFor(pending.getId())).singleElement().satisfies(event -> {
            assertThat(event.getEventType()).isEqualTo(BookingEventType.EXPIRED);
            assertThat(event.getOccurredAt()).isEqualTo(expiresAt);
            assertThat(event.getFromStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(event.getToStatus()).isEqualTo(BookingStatus.EXPIRED);
        });
        ArgumentCaptor<BookingNotification> notificationCaptor =
                ArgumentCaptor.forClass(BookingNotification.class);
        verify(notificationPort).notify(notificationCaptor.capture());
        verifyNoMoreInteractions(notificationPort);
        assertThat(notificationCaptor.getValue().occurredAt()).isEqualTo(expiresAt);
    }

    @Test
    void commitsExpirationInItsOwnTransactionWhenCallerRollsBack() {
        Resource resource = persistResource("Cancha 1", "cancha 1");
        Instant baseStart = NOW.plus(Duration.ofHours(2));
        Booking pending = persistPending(resource, baseStart, "rollback@example.com", NOW);
        Instant expirationTime = NOW.plus(PENDING_EXPIRATION);

        TransactionTemplate callerTransaction = new TransactionTemplate(transactionManager);
        callerTransaction.executeWithoutResult(status -> {
            expirationService.expireForEmail("rollback@example.com", expirationTime);
            status.setRollbackOnly();
        });

        Booking expired = reload(pending);
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(expirationTime);
        assertThat(expired.getOccupancyKey())
                .isEqualTo(BookingKeys.terminalKey(expired.getId()));
        assertThat(expired.getPendingEmailKey())
                .isEqualTo(BookingKeys.terminalKey(expired.getId()));

        assertThat(eventsFor(pending.getId())).singleElement().satisfies(event -> {
            assertThat(event.getEventType()).isEqualTo(BookingEventType.EXPIRED);
            assertThat(event.getOccurredAt()).isEqualTo(expirationTime);
            assertThat(event.getFromStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(event.getToStatus()).isEqualTo(BookingStatus.EXPIRED);
        });
        ArgumentCaptor<BookingNotification> notificationCaptor =
                ArgumentCaptor.forClass(BookingNotification.class);
        verify(notificationPort).notify(notificationCaptor.capture());
        verifyNoMoreInteractions(notificationPort);
        assertThat(notificationCaptor.getValue().bookingId()).isEqualTo(pending.getId());
        assertThat(notificationCaptor.getValue().occurredAt()).isEqualTo(expirationTime);
        assertThat(notificationCaptor.getValue().toStatus()).isEqualTo(BookingStatus.EXPIRED);
    }

    private List<BookingEvent> eventsFor(UUID bookingId) {
        return bookingEventRepository.findByBookingIdOrderByOccurredAtAscIdAsc(bookingId);
    }

    private Booking reload(Booking booking) {
        return bookingRepository.findById(booking.getId()).orElseThrow();
    }

    private Resource persistResource(String name, String nameNormalized) {
        Resource resource = new Resource(
                name,
                nameNormalized,
                ResourceType.COURT,
                10,
                null,
                null,
                "UTC",
                30,
                0,
                List.of(new ScheduleWindow(
                        DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))),
                NOW);
        return resourceRepository.saveAndFlush(resource);
    }

    private Booking persistPending(
            Resource resource,
            Instant startAt,
            String email,
            Instant createdAt) {
        return bookingRepository.saveAndFlush(newBooking(resource, startAt, email, createdAt));
    }

    private Booking persistConfirmed(
            Resource resource,
            Instant startAt,
            String email,
            Instant createdAt) {
        Booking booking = newBooking(resource, startAt, email, createdAt);
        booking.confirm(createdAt.plusSeconds(30));
        return bookingRepository.saveAndFlush(booking);
    }

    private Booking persistCancelled(
            Resource resource,
            Instant startAt,
            String email,
            Instant createdAt) {
        Booking booking = newBooking(resource, startAt, email, createdAt);
        booking.cancel(createdAt.plusSeconds(30));
        return bookingRepository.saveAndFlush(booking);
    }

    private Booking newBooking(
            Resource resource,
            Instant startAt,
            String email,
            Instant createdAt) {
        String normalizedEmail = email.toLowerCase(Locale.ROOT);
        return new Booking(
                resource,
                startAt,
                startAt.plus(SLOT_DURATION),
                "Ana Pérez",
                email,
                normalizedEmail,
                "+5491112345678",
                "Primera visita",
                PENDING_EXPIRATION,
                createdAt);
    }
}
