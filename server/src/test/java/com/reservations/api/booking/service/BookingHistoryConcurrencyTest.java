package com.reservations.api.booking.service;

import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.api.dto.CreateBookingRequest;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingEvent;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.notification.BookingNotification;
import com.reservations.api.booking.notification.BookingNotificationPort;
import com.reservations.api.booking.repository.BookingEventRepository;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.resource.service.ResourceService;
import com.reservations.api.shared.error.ApiException;
import com.reservations.api.support.MutableClock;
import com.reservations.api.support.TestDatabaseCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import({
        BookingHistoryConcurrencyTest.ClockConfiguration.class,
        BookingHistoryConcurrencyTest.NotificationConfiguration.class
})
class BookingHistoryConcurrencyTest {

    private static final int ITERATIONS = 10;
    private static final int CONCURRENT_CREATIONS = 8;
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final Duration SLOT_DURATION = Duration.ofHours(1);
    private static final Instant NOW = Instant.parse("2026-12-21T08:00:00Z");
    private static final Instant EXPIRES_AT = NOW.plus(Duration.ofMinutes(5));
    private static final Instant RANGE_START = Instant.parse("2026-12-20T00:00:00Z");
    private static final Instant RANGE_END = Instant.parse("2026-12-23T00:00:00Z");
    private static final List<BookingStatus> ALL_STATUSES = List.of(BookingStatus.values());

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(NOW);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class NotificationConfiguration {

        @Bean
        @Primary
        RecordingNotificationPort recordingNotificationPort() {
            return new RecordingNotificationPort();
        }
    }

    static final class RecordingNotificationPort implements BookingNotificationPort {

        private final List<BookingNotification> notifications = new CopyOnWriteArrayList<>();

        @Override
        public void notify(BookingNotification notification) {
            notifications.add(notification);
        }

        List<BookingNotification> snapshot() {
            return List.copyOf(notifications);
        }

        void clear() {
            notifications.clear();
        }
    }

    @Autowired
    private BookingService bookingService;

    @Autowired
    private ResourceService resourceService;

    @Autowired
    private PendingBookingExpirationService pendingBookingExpirationService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingEventRepository bookingEventRepository;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private RecordingNotificationPort notificationPort;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanDatabase() {
        resetIteration();
    }

    @Test
    void simultaneousCreatesForSameSlotLeaveOneBookingOneEventAndOneNotification()
            throws Exception {
        Instant startAt = slot(10);
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            resetIteration();
            int currentIteration = iteration;
            UUID resourceId = createResource("Create race " + currentIteration);
            List<Supplier<OperationOutcome>> operations = new ArrayList<>();
            for (int index = 0; index < CONCURRENT_CREATIONS; index++) {
                String email = "create-race-" + currentIteration + "-" + index
                        + "@example.com";
                operations.add(() -> createOutcome(resourceId, startAt, email));
            }

            List<OperationOutcome> outcomes = runConcurrently(operations);

            assertNoUnexpectedFailures(outcomes);
            assertThat(outcomes).filteredOn(outcome -> outcome.status() == 201).hasSize(1);
            assertThat(outcomes)
                    .filteredOn(outcome -> outcome.status() == 409
                            && "SLOT_NOT_AVAILABLE".equals(outcome.code()))
                    .hasSize(CONCURRENT_CREATIONS - 1);

            OperationOutcome winnerOutcome = outcomes.stream()
                    .filter(outcome -> outcome.status() == 201)
                    .findFirst()
                    .orElseThrow();
            UUID bookingId = winnerOutcome.bookingId();
            assertThat(bookingId).isNotNull();

            List<Booking> bookings = bookingsForResource(resourceId);
            assertThat(bookings).hasSize(1);
            Booking stored = bookings.get(0);
            assertThat(stored.getId()).isEqualTo(bookingId);
            assertThat(stored.getStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(stored.getStartAt()).isEqualTo(startAt);
            assertThat(stored.getEndAt()).isEqualTo(startAt.plus(SLOT_DURATION));
            assertThat(stored.getCreatedAt()).isEqualTo(NOW);

            List<BookingEvent> events = eventsFor(bookingId);
            assertThat(events).singleElement().satisfies(event -> {
                assertThat(event.getEventType()).isEqualTo(BookingEventType.CREATED);
                assertThat(event.getResourceId()).isEqualTo(resourceId);
                assertThat(event.getOccurredAt()).isEqualTo(NOW);
                assertThat(event.getFromStatus()).isNull();
                assertThat(event.getToStatus()).isEqualTo(BookingStatus.PENDING);
                assertThat(event.getStartAt()).isEqualTo(startAt);
                assertThat(event.getEndAt()).isEqualTo(startAt.plus(SLOT_DURATION));
                assertThat(event.getPreviousStartAt()).isNull();
                assertThat(event.getPreviousEndAt()).isNull();
            });

            List<BookingNotification> notifications = notificationPort.snapshot();
            assertThat(notifications).hasSize(1);
            assertNotification(
                    notifications.get(0),
                    bookingId,
                    resourceId,
                    BookingEventType.CREATED,
                    null,
                    BookingStatus.PENDING,
                    NOW,
                    startAt,
                    startAt.plus(SLOT_DURATION),
                    null,
                    null);
        }
    }

    @Test
    void simultaneousConfirmationsLeaveSingleTransitionEventAndNotification()
            throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            resetIteration();
            UUID resourceId = createResource("Confirm race " + iteration);
            String email = "confirm-race-" + iteration + "@example.com";
            UUID bookingId = createPending(resourceId, slot(10), email);
            notificationPort.clear();

            List<OperationOutcome> outcomes = runConcurrently(List.of(
                    () -> confirmOutcome(bookingId, email),
                    () -> confirmOutcome(bookingId, email)));

            assertNoUnexpectedFailures(outcomes);
            assertThat(outcomes).allSatisfy(outcome -> {
                assertThat(outcome.status()).isEqualTo(200);
                assertThat(outcome.bookingId()).isEqualTo(bookingId);
                assertThat(outcome.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
            });

            Booking stored = reload(bookingId);
            assertThat(stored.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(stored.getConfirmedAt()).isEqualTo(NOW);
            assertThat(stored.getCancelledAt()).isNull();
            assertThat(stored.getExpiredAt()).isNull();

            List<BookingEvent> events = eventsFor(bookingId);
            assertThat(events)
                    .extracting(BookingEvent::getEventType)
                    .containsExactly(BookingEventType.CREATED, BookingEventType.CONFIRMED);
            assertEventChain(events, stored);
            assertTransitionEvent(
                    events.get(1),
                    resourceId,
                    BookingEventType.CONFIRMED,
                    BookingStatus.PENDING,
                    BookingStatus.CONFIRMED,
                    NOW,
                    slot(10),
                    slot(11),
                    null,
                    null);

            List<BookingNotification> notifications = notificationPort.snapshot();
            assertThat(notifications).hasSize(1);
            assertNotification(
                    notifications.get(0),
                    bookingId,
                    resourceId,
                    BookingEventType.CONFIRMED,
                    BookingStatus.PENDING,
                    BookingStatus.CONFIRMED,
                    NOW,
                    slot(10),
                    slot(11),
                    null,
                    null);
        }
    }

    @Test
    void simultaneousCancellationsLeaveSingleTransitionEventAndNotification()
            throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            resetIteration();
            UUID resourceId = createResource("Cancel race " + iteration);
            String email = "cancel-race-" + iteration + "@example.com";
            UUID bookingId = createPending(resourceId, slot(10), email);
            notificationPort.clear();

            List<OperationOutcome> outcomes = runConcurrently(List.of(
                    () -> cancelOutcome(bookingId, email),
                    () -> cancelOutcome(bookingId, email)));

            assertNoUnexpectedFailures(outcomes);
            assertThat(outcomes).allSatisfy(outcome -> {
                assertThat(outcome.status()).isEqualTo(200);
                assertThat(outcome.bookingId()).isEqualTo(bookingId);
                assertThat(outcome.bookingStatus()).isEqualTo(BookingStatus.CANCELLED);
            });

            Booking stored = reload(bookingId);
            assertThat(stored.getStatus()).isEqualTo(BookingStatus.CANCELLED);
            assertThat(stored.getCancelledAt()).isEqualTo(NOW);
            assertThat(stored.getConfirmedAt()).isNull();
            assertThat(stored.getExpiredAt()).isNull();

            List<BookingEvent> events = eventsFor(bookingId);
            assertThat(events)
                    .extracting(BookingEvent::getEventType)
                    .containsExactly(BookingEventType.CREATED, BookingEventType.CANCELLED);
            assertEventChain(events, stored);
            assertTransitionEvent(
                    events.get(1),
                    resourceId,
                    BookingEventType.CANCELLED,
                    BookingStatus.PENDING,
                    BookingStatus.CANCELLED,
                    NOW,
                    slot(10),
                    slot(11),
                    null,
                    null);

            List<BookingNotification> notifications = notificationPort.snapshot();
            assertThat(notifications).hasSize(1);
            assertNotification(
                    notifications.get(0),
                    bookingId,
                    resourceId,
                    BookingEventType.CANCELLED,
                    BookingStatus.PENDING,
                    BookingStatus.CANCELLED,
                    NOW,
                    slot(10),
                    slot(11),
                    null,
                    null);
        }
    }

    @Test
    void concurrentConfirmAndCancelRecordOnlyPersistedTransitionsWithoutDuplicates()
            throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            resetIteration();
            UUID resourceId = createResource("Confirm cancel race " + iteration);
            String email = "confirm-cancel-race-" + iteration + "@example.com";
            UUID bookingId = createPending(resourceId, slot(10), email);
            notificationPort.clear();

            List<OperationOutcome> outcomes = runConcurrently(List.of(
                    () -> confirmOutcome(bookingId, email),
                    () -> cancelOutcome(bookingId, email)));

            assertNoUnexpectedFailures(outcomes);
            OperationOutcome confirmOutcome = outcomes.get(0);
            OperationOutcome cancelOutcome = outcomes.get(1);
            assertThat(cancelOutcome.status()).isEqualTo(200);
            assertThat(cancelOutcome.bookingId()).isEqualTo(bookingId);
            assertThat(cancelOutcome.bookingStatus()).isEqualTo(BookingStatus.CANCELLED);
            assertThat(confirmOutcome.status()).isIn(200, 409);
            if (confirmOutcome.status() == 200) {
                assertThat(confirmOutcome.bookingId()).isEqualTo(bookingId);
                assertThat(confirmOutcome.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
            } else {
                assertThat(confirmOutcome.code()).isEqualTo("INVALID_BOOKING_STATE");
            }

            Booking stored = reload(bookingId);
            assertThat(stored.getStatus()).isEqualTo(BookingStatus.CANCELLED);
            assertThat(stored.getCancelledAt()).isEqualTo(NOW);
            assertThat(stored.getConfirmedAt())
                    .isEqualTo(confirmOutcome.status() == 200 ? NOW : null);
            assertThat(stored.getExpiredAt()).isNull();

            List<BookingEvent> events = eventsFor(bookingId);
            assertEventChain(events, stored);
            List<BookingNotification> notifications = notificationPort.snapshot();

            if (confirmOutcome.status() == 200) {
                assertThat(events)
                        .extracting(BookingEvent::getEventType)
                        .containsExactly(
                                BookingEventType.CREATED,
                                BookingEventType.CONFIRMED,
                                BookingEventType.CANCELLED);
                assertTransitionEvent(
                        events.get(1),
                        resourceId,
                        BookingEventType.CONFIRMED,
                        BookingStatus.PENDING,
                        BookingStatus.CONFIRMED,
                        NOW,
                        slot(10),
                        slot(11),
                        null,
                        null);
                assertTransitionEvent(
                        events.get(2),
                        resourceId,
                        BookingEventType.CANCELLED,
                        BookingStatus.CONFIRMED,
                        BookingStatus.CANCELLED,
                        NOW,
                        slot(10),
                        slot(11),
                        null,
                        null);
                assertThat(notifications)
                        .extracting(BookingNotification::eventType)
                        .containsExactlyInAnyOrder(
                                BookingEventType.CONFIRMED, BookingEventType.CANCELLED);
                assertNotification(
                        notificationOfType(notifications, BookingEventType.CONFIRMED),
                        bookingId,
                        resourceId,
                        BookingEventType.CONFIRMED,
                        BookingStatus.PENDING,
                        BookingStatus.CONFIRMED,
                        NOW,
                        slot(10),
                        slot(11),
                        null,
                        null);
                assertNotification(
                        notificationOfType(notifications, BookingEventType.CANCELLED),
                        bookingId,
                        resourceId,
                        BookingEventType.CANCELLED,
                        BookingStatus.CONFIRMED,
                        BookingStatus.CANCELLED,
                        NOW,
                        slot(10),
                        slot(11),
                        null,
                        null);
            } else {
                assertThat(events)
                        .extracting(BookingEvent::getEventType)
                        .containsExactly(
                                BookingEventType.CREATED, BookingEventType.CANCELLED);
                assertTransitionEvent(
                        events.get(1),
                        resourceId,
                        BookingEventType.CANCELLED,
                        BookingStatus.PENDING,
                        BookingStatus.CANCELLED,
                        NOW,
                        slot(10),
                        slot(11),
                        null,
                        null);
                assertThat(notifications).hasSize(1);
                assertNotification(
                        notifications.get(0),
                        bookingId,
                        resourceId,
                        BookingEventType.CANCELLED,
                        BookingStatus.PENDING,
                        BookingStatus.CANCELLED,
                        NOW,
                        slot(10),
                        slot(11),
                        null,
                        null);
            }
        }
    }

    @Test
    void simultaneousReschedulesToSameDestinationRecordSingleRescheduleAndKeepLoserOriginal()
            throws Exception {
        Instant firstOriginal = slot(9);
        Instant secondOriginal = slot(10);
        Instant destination = slot(11);
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            resetIteration();
            UUID resourceId = createResource("Reschedule race " + iteration);
            String firstEmail = "reschedule-race-a-" + iteration + "@example.com";
            String secondEmail = "reschedule-race-b-" + iteration + "@example.com";
            UUID firstId = createConfirmed(resourceId, firstOriginal, firstEmail);
            UUID secondId = createConfirmed(resourceId, secondOriginal, secondEmail);
            notificationPort.clear();

            List<OperationOutcome> outcomes = runConcurrently(List.of(
                    () -> rescheduleOutcome(firstId, destination, firstEmail),
                    () -> rescheduleOutcome(secondId, destination, secondEmail)));

            assertNoUnexpectedFailures(outcomes);
            assertThat(outcomes).filteredOn(outcome -> outcome.status() == 200).hasSize(1);
            assertThat(outcomes)
                    .filteredOn(outcome -> outcome.status() == 409
                            && "SLOT_NOT_AVAILABLE".equals(outcome.code()))
                    .hasSize(1);

            int winnerIndex = outcomes.get(0).status() == 200 ? 0 : 1;
            int loserIndex = 1 - winnerIndex;
            UUID[] bookingIds = {firstId, secondId};
            Instant[] originalStarts = {firstOriginal, secondOriginal};
            UUID winnerId = bookingIds[winnerIndex];
            UUID loserId = bookingIds[loserIndex];

            OperationOutcome winnerOutcome = outcomes.get(winnerIndex);
            assertThat(winnerOutcome.bookingId()).isEqualTo(winnerId);
            assertThat(winnerOutcome.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(winnerOutcome.startAt()).isEqualTo(destination);
            assertThat(winnerOutcome.previousStartAt())
                    .isEqualTo(originalStarts[winnerIndex]);

            Booking winner = reload(winnerId);
            assertThat(winner.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(winner.getStartAt()).isEqualTo(destination);
            assertThat(winner.getEndAt()).isEqualTo(destination.plus(SLOT_DURATION));
            assertThat(winner.getPreviousStartAt())
                    .isEqualTo(originalStarts[winnerIndex]);
            assertThat(winner.getPreviousEndAt())
                    .isEqualTo(originalStarts[winnerIndex].plus(SLOT_DURATION));
            assertThat(winner.getReprogrammedAt()).isEqualTo(NOW);

            Booking loser = reload(loserId);
            assertThat(loser.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(loser.getStartAt()).isEqualTo(originalStarts[loserIndex]);
            assertThat(loser.getEndAt())
                    .isEqualTo(originalStarts[loserIndex].plus(SLOT_DURATION));
            assertThat(loser.getPreviousStartAt()).isNull();
            assertThat(loser.getPreviousEndAt()).isNull();
            assertThat(loser.getReprogrammedAt()).isNull();

            List<BookingEvent> winnerEvents = eventsFor(winnerId);
            assertThat(winnerEvents)
                    .extracting(BookingEvent::getEventType)
                    .containsExactly(
                            BookingEventType.CREATED,
                            BookingEventType.CONFIRMED,
                            BookingEventType.RESCHEDULED);
            assertEventChain(winnerEvents, winner);
            assertTransitionEvent(
                    winnerEvents.get(2),
                    resourceId,
                    BookingEventType.RESCHEDULED,
                    BookingStatus.CONFIRMED,
                    BookingStatus.CONFIRMED,
                    NOW,
                    destination,
                    destination.plus(SLOT_DURATION),
                    originalStarts[winnerIndex],
                    originalStarts[winnerIndex].plus(SLOT_DURATION));

            List<BookingEvent> loserEvents = eventsFor(loserId);
            assertThat(loserEvents)
                    .extracting(BookingEvent::getEventType)
                    .containsExactly(BookingEventType.CREATED, BookingEventType.CONFIRMED);
            assertEventChain(loserEvents, loser);

            List<BookingNotification> notifications = notificationPort.snapshot();
            assertThat(notifications).hasSize(1);
            assertNotification(
                    notifications.get(0),
                    winnerId,
                    resourceId,
                    BookingEventType.RESCHEDULED,
                    BookingStatus.CONFIRMED,
                    BookingStatus.CONFIRMED,
                    NOW,
                    destination,
                    destination.plus(SLOT_DURATION),
                    originalStarts[winnerIndex],
                    originalStarts[winnerIndex].plus(SLOT_DURATION));
        }
    }

    @Test
    void expirationAtBoundaryRacingConfirmationLeavesSingleCoherentTransition()
            throws Exception {
        Instant confirmTime = EXPIRES_AT.minusSeconds(1);
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            resetIteration();
            UUID resourceId = createResource("Expiration race " + iteration);
            String email = "expiration-race-" + iteration + "@example.com";
            UUID bookingId = createPending(resourceId, slot(10), email);
            Booking pending = reload(bookingId);
            assertThat(pending.getExpiresAt()).isEqualTo(EXPIRES_AT);
            notificationPort.clear();
            clock.setInstant(confirmTime);

            List<OperationOutcome> outcomes = runConcurrently(List.of(
                    () -> confirmOutcome(bookingId, email),
                    () -> expireOutcome(resourceId, EXPIRES_AT)));

            assertNoUnexpectedFailures(outcomes);
            assertThat(outcomes.get(1).status()).isEqualTo(200);
            OperationOutcome confirmOutcome = outcomes.get(0);
            assertThat(confirmOutcome.status()).isIn(200, 409);

            Booking stored = reload(bookingId);
            List<BookingEvent> events = eventsFor(bookingId);
            List<BookingNotification> notifications = notificationPort.snapshot();
            assertEventChain(events, stored);
            assertThat(events).hasSize(2);
            assertThat(notifications).hasSize(1);

            if (confirmOutcome.status() == 200) {
                assertThat(confirmOutcome.bookingId()).isEqualTo(bookingId);
                assertThat(confirmOutcome.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
                assertThat(stored.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
                assertThat(stored.getConfirmedAt()).isEqualTo(confirmTime);
                assertThat(stored.getExpiredAt()).isNull();
                assertThat(events.get(1).getEventType()).isEqualTo(BookingEventType.CONFIRMED);
                assertTransitionEvent(
                        events.get(1),
                        resourceId,
                        BookingEventType.CONFIRMED,
                        BookingStatus.PENDING,
                        BookingStatus.CONFIRMED,
                        confirmTime,
                        slot(10),
                        slot(11),
                        null,
                        null);
                assertNotification(
                        notifications.get(0),
                        bookingId,
                        resourceId,
                        BookingEventType.CONFIRMED,
                        BookingStatus.PENDING,
                        BookingStatus.CONFIRMED,
                        confirmTime,
                        slot(10),
                        slot(11),
                        null,
                        null);
            } else {
                assertThat(confirmOutcome.code()).isEqualTo("BOOKING_EXPIRED");
                assertThat(stored.getStatus()).isEqualTo(BookingStatus.EXPIRED);
                assertThat(stored.getExpiredAt()).isEqualTo(EXPIRES_AT);
                assertThat(stored.getConfirmedAt()).isNull();
                assertThat(events.get(1).getEventType()).isEqualTo(BookingEventType.EXPIRED);
                assertTransitionEvent(
                        events.get(1),
                        resourceId,
                        BookingEventType.EXPIRED,
                        BookingStatus.PENDING,
                        BookingStatus.EXPIRED,
                        EXPIRES_AT,
                        slot(10),
                        slot(11),
                        null,
                        null);
                assertNotification(
                        notifications.get(0),
                        bookingId,
                        resourceId,
                        BookingEventType.EXPIRED,
                        BookingStatus.PENDING,
                        BookingStatus.EXPIRED,
                        EXPIRES_AT,
                        slot(10),
                        slot(11),
                        null,
                        null);
            }
        }
    }

    private void resetIteration() {
        clock.setInstant(NOW);
        new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
        resourceRepository.deleteAll();
        notificationPort.clear();
    }

    private List<OperationOutcome> runConcurrently(List<Supplier<OperationOutcome>> operations)
            throws Exception {
        int threads = operations.size();
        CyclicBarrier startBarrier = new CyclicBarrier(threads);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<OperationOutcome>> futures = new ArrayList<>();
            for (Supplier<OperationOutcome> operation : operations) {
                futures.add(executor.submit(() -> {
                    startBarrier.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
                    return operation.get();
                }));
            }
            List<OperationOutcome> outcomes = new ArrayList<>();
            for (Future<OperationOutcome> future : futures) {
                outcomes.add(future.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS));
            }
            return List.copyOf(outcomes);
        } finally {
            executor.shutdownNow();
        }
    }

    private OperationOutcome createOutcome(UUID resourceId, Instant startAt, String email) {
        return perform(201, () -> bookingService.create(
                new CreateBookingRequest(resourceId, startAt, "Cliente", email, null, null)));
    }

    private OperationOutcome confirmOutcome(UUID bookingId, String email) {
        return perform(200, () -> bookingService.confirm(bookingId, email));
    }

    private OperationOutcome cancelOutcome(UUID bookingId, String email) {
        return perform(200, () -> bookingService.cancel(bookingId, email));
    }

    private OperationOutcome rescheduleOutcome(UUID bookingId, Instant startAt, String email) {
        return perform(200, () -> bookingService.reschedule(bookingId, startAt, email));
    }

    private OperationOutcome expireOutcome(UUID resourceId, Instant expirationBoundary) {
        try {
            pendingBookingExpirationService.expireForResource(
                    resourceId, expirationBoundary);
            return new OperationOutcome(200, null, null, null, null, null, null);
        } catch (ApiException exception) {
            return new OperationOutcome(
                    exception.getStatus().value(),
                    exception.getErrorCode().name(),
                    null,
                    null,
                    null,
                    null,
                    exception);
        } catch (PessimisticLockingFailureException exception) {
            return new OperationOutcome(
                    409, "RESOURCE_BUSY", null, null, null, null, exception);
        } catch (RuntimeException exception) {
            return new OperationOutcome(
                    500, "UNEXPECTED", null, null, null, null, exception);
        }
    }

    private OperationOutcome perform(int successStatus, Supplier<BookingResponse> operation) {
        try {
            BookingResponse response = operation.get();
            return new OperationOutcome(
                    successStatus,
                    null,
                    response.id(),
                    response.status(),
                    response.startAt(),
                    response.previousStartAt(),
                    null);
        } catch (ApiException exception) {
            return new OperationOutcome(
                    exception.getStatus().value(),
                    exception.getErrorCode().name(),
                    null,
                    null,
                    null,
                    null,
                    exception);
        } catch (PessimisticLockingFailureException exception) {
            return new OperationOutcome(
                    409, "RESOURCE_BUSY", null, null, null, null, exception);
        } catch (RuntimeException exception) {
            return new OperationOutcome(
                    500, "UNEXPECTED", null, null, null, null, exception);
        }
    }

    private static void assertNoUnexpectedFailures(List<OperationOutcome> outcomes) {
        assertThat(outcomes)
                .as("Unexpected failures: %s", outcomes.stream()
                        .filter(outcome -> outcome.status() == 500)
                        .map(outcome -> outcome.failure() == null
                                ? "unknown"
                                : outcome.failure().getClass().getName()
                                        + ": " + outcome.failure().getMessage())
                        .toList())
                .noneMatch(outcome -> outcome.status() == 500);
    }

    private UUID createResource(String name) {
        return resourceService.create(new CreateResourceRequest(
                        name,
                        ResourceType.COURT,
                        1,
                        "Sede",
                        "Recurso de prueba de concurrencia de historial",
                        "UTC",
                        60,
                        0,
                        List.of(new ScheduleWindowRequest(
                                DayOfWeek.MONDAY,
                                LocalTime.of(9, 0),
                                LocalTime.of(12, 0)))))
                .id();
    }

    private UUID createPending(UUID resourceId, Instant startAt, String email) {
        BookingResponse response = bookingService.create(
                new CreateBookingRequest(resourceId, startAt, "Cliente", email, null, null));
        assertThat(response.status()).isEqualTo(BookingStatus.PENDING);
        return response.id();
    }

    private UUID createConfirmed(UUID resourceId, Instant startAt, String email) {
        UUID bookingId = createPending(resourceId, startAt, email);
        BookingResponse confirmed = bookingService.confirm(bookingId, email);
        assertThat(confirmed.status()).isEqualTo(BookingStatus.CONFIRMED);
        return bookingId;
    }

    private Booking reload(UUID bookingId) {
        return inFreshReadOnlyTransaction(
                () -> bookingRepository.findById(bookingId).orElseThrow());
    }

    private List<Booking> bookingsForResource(UUID resourceId) {
        return inFreshReadOnlyTransaction(() -> bookingRepository.findOverlappingByResource(
                resourceId, ALL_STATUSES, RANGE_START, RANGE_END));
    }

    private List<BookingEvent> eventsFor(UUID bookingId) {
        return inFreshReadOnlyTransaction(
                () -> bookingEventRepository.findByBookingIdOrderByOccurredAtAscIdAsc(
                        bookingId));
    }

    private <T> T inFreshReadOnlyTransaction(Supplier<T> action) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setReadOnly(true);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transactionTemplate.execute(status -> action.get());
    }

    private static void assertEventChain(List<BookingEvent> events, Booking stored) {
        assertThat(events).isNotEmpty();
        assertThat(events.get(0).getEventType()).isEqualTo(BookingEventType.CREATED);
        assertThat(events.get(0).getFromStatus()).isNull();
        assertThat(events.get(0).getToStatus()).isEqualTo(BookingStatus.PENDING);
        for (int index = 1; index < events.size(); index++) {
            assertThat(events.get(index).getFromStatus())
                    .isEqualTo(events.get(index - 1).getToStatus());
        }
        assertThat(events.get(events.size() - 1).getToStatus())
                .isEqualTo(stored.getStatus());
    }

    private static void assertTransitionEvent(
            BookingEvent event,
            UUID resourceId,
            BookingEventType eventType,
            BookingStatus fromStatus,
            BookingStatus toStatus,
            Instant occurredAt,
            Instant startAt,
            Instant endAt,
            Instant previousStartAt,
            Instant previousEndAt) {
        assertThat(event.getEventType()).isEqualTo(eventType);
        assertThat(event.getResourceId()).isEqualTo(resourceId);
        assertThat(event.getFromStatus()).isEqualTo(fromStatus);
        assertThat(event.getToStatus()).isEqualTo(toStatus);
        assertThat(event.getOccurredAt()).isEqualTo(occurredAt);
        assertThat(event.getStartAt()).isEqualTo(startAt);
        assertThat(event.getEndAt()).isEqualTo(endAt);
        assertThat(event.getPreviousStartAt()).isEqualTo(previousStartAt);
        assertThat(event.getPreviousEndAt()).isEqualTo(previousEndAt);
    }

    private static void assertNotification(
            BookingNotification notification,
            UUID bookingId,
            UUID resourceId,
            BookingEventType eventType,
            BookingStatus fromStatus,
            BookingStatus toStatus,
            Instant occurredAt,
            Instant startAt,
            Instant endAt,
            Instant previousStartAt,
            Instant previousEndAt) {
        assertThat(notification.bookingId()).isEqualTo(bookingId);
        assertThat(notification.resourceId()).isEqualTo(resourceId);
        assertThat(notification.eventType()).isEqualTo(eventType);
        assertThat(notification.fromStatus()).isEqualTo(fromStatus);
        assertThat(notification.toStatus()).isEqualTo(toStatus);
        assertThat(notification.occurredAt()).isEqualTo(occurredAt);
        assertThat(notification.startAt()).isEqualTo(startAt);
        assertThat(notification.endAt()).isEqualTo(endAt);
        assertThat(notification.previousStartAt()).isEqualTo(previousStartAt);
        assertThat(notification.previousEndAt()).isEqualTo(previousEndAt);
    }

    private static BookingNotification notificationOfType(
            List<BookingNotification> notifications,
            BookingEventType eventType) {
        return notifications.stream()
                .filter(notification -> notification.eventType() == eventType)
                .findFirst()
                .orElseThrow();
    }

    private static Instant slot(int hour) {
        return Instant.parse("2026-12-21T%02d:00:00Z".formatted(hour));
    }

    private record OperationOutcome(
            int status,
            String code,
            UUID bookingId,
            BookingStatus bookingStatus,
            Instant startAt,
            Instant previousStartAt,
            Throwable failure) {
    }
}
