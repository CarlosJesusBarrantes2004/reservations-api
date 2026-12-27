package com.reservations.api.booking.service;

import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.api.dto.CreateBookingRequest;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import com.reservations.api.resource.domain.Resource;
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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class BookingConcurrencyTest {

    private static final int ITERATIONS = 10;
    private static final int CONCURRENT_CREATIONS = 8;
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private static final Duration SLOT_DURATION = Duration.ofHours(1);
    private static final Instant NOW = Instant.parse("2026-12-21T08:00:00Z");
    private static final Instant EXPIRES_AT = NOW.plus(Duration.ofMinutes(5));
    private static final Instant RANGE_START = Instant.parse("2026-12-20T00:00:00Z");
    private static final Instant RANGE_END = Instant.parse("2026-12-23T00:00:00Z");
    private static final List<BookingStatus> ACTIVE_STATUSES =
            List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);
    private static final List<BookingStatus> ALL_STATUSES = List.of(BookingStatus.values());

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(NOW);
        }
    }

    @Autowired
    private BookingService bookingService;

    @Autowired
    private ResourceService resourceService;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanDatabase() {
        clock.setInstant(NOW);
        new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
        resourceRepository.deleteAll();
    }

    @Test
    void simultaneousCreatesForSameSlotLeaveExactlyOneActiveBooking() throws Exception {
        Instant startAt = slot(10);
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            UUID resourceId = createResource("Same slot " + iteration);
            List<Supplier<OperationOutcome>> operations = new ArrayList<>();
            for (int index = 0; index < CONCURRENT_CREATIONS; index++) {
                String email = "same-slot-" + iteration + "-" + index + "@example.com";
                operations.add(() -> createOutcome(resourceId, startAt, email));
            }

            List<OperationOutcome> outcomes = runConcurrently(operations);

            assertNoUnexpectedFailures(outcomes);
            assertThat(outcomes).filteredOn(outcome -> outcome.status() == 201).hasSize(1);
            assertThat(outcomes)
                    .filteredOn(outcome -> outcome.status() == 409
                            && "SLOT_NOT_AVAILABLE".equals(outcome.code()))
                    .hasSize(CONCURRENT_CREATIONS - 1);

            List<Booking> active = activeBookings(resourceId);
            assertThat(active).hasSize(1);
            assertThat(active.get(0).getStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(active.get(0).getStartAt()).isEqualTo(startAt);
            assertThat(active.get(0).getEndAt()).isEqualTo(startAt.plus(SLOT_DURATION));
            assertNoOverlappingActiveBookings(active);
        }
    }

    @Test
    void simultaneousCreatesWithSameEmailAllowOnlyOnePendingAcrossSlotsAndResources()
            throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            UUID resourceId = createResource("Same email same resource " + iteration);
            String sameResourceFirstEmail = "Same.Email." + iteration + "@Example.com";
            String sameResourceSecondEmail = "same.email." + iteration + "@example.com";

            List<OperationOutcome> sameResource = runConcurrently(List.of(
                    () -> createOutcome(resourceId, slot(10), sameResourceFirstEmail),
                    () -> createOutcome(resourceId, slot(11), sameResourceSecondEmail)));

            assertSinglePendingEmailWinner(sameResource);
            String normalizedSameResourceEmail =
                    "same.email." + iteration + "@example.com";
            List<Booking> sameEmailBookings = bookingsByEmail(normalizedSameResourceEmail);
            assertThat(sameEmailBookings).hasSize(1);
            assertThat(sameEmailBookings.get(0).getStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(bookingsForResource(resourceId)).hasSize(1);

            UUID firstResource = createResource("Same email different resource A " + iteration);
            UUID secondResource = createResource("Same email different resource B " + iteration);
            String crossResourceFirstEmail = "Cross.Email." + iteration + "@Example.com";
            String crossResourceSecondEmail = "cross.email." + iteration + "@example.com";

            List<OperationOutcome> differentResources = runConcurrently(List.of(
                    () -> createOutcome(firstResource, slot(10), crossResourceFirstEmail),
                    () -> createOutcome(secondResource, slot(11), crossResourceSecondEmail)));

            assertSinglePendingEmailWinner(differentResources);
            String normalizedCrossResourceEmail =
                    "cross.email." + iteration + "@example.com";
            List<Booking> crossResourceBookings = bookingsByEmail(normalizedCrossResourceEmail);
            assertThat(crossResourceBookings).hasSize(1);
            assertThat(crossResourceBookings.get(0).getStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(bookingsForResource(firstResource).size()
                    + bookingsForResource(secondResource).size()).isEqualTo(1);
        }
    }

    @Test
    void createConfirmAndRescheduleCompetingForSameSlotKeepSingleOccupantAndLosersUnchanged()
            throws Exception {
        Instant moverSlot = slot(9);
        Instant target = slot(10);
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            UUID resourceId = createResource("Competing operations " + iteration);
            String pendingEmail = "pending-competition-" + iteration + "@example.com";
            String moverEmail = "mover-competition-" + iteration + "@example.com";
            String newcomerEmail = "newcomer-competition-" + iteration + "@example.com";
            UUID pendingId = createPending(resourceId, target, pendingEmail);
            UUID moverId = createConfirmed(resourceId, moverSlot, moverEmail);

            List<OperationOutcome> outcomes = runConcurrently(List.of(
                    () -> createOutcome(resourceId, target, newcomerEmail),
                    () -> confirmOutcome(pendingId, pendingEmail),
                    () -> rescheduleOutcome(moverId, target, moverEmail)));

            assertNoUnexpectedFailures(outcomes);
            OperationOutcome createOutcome = outcomes.get(0);
            assertThat(createOutcome.status()).isEqualTo(409);
            assertThat(createOutcome.code()).isEqualTo("SLOT_NOT_AVAILABLE");

            OperationOutcome confirmOutcome = outcomes.get(1);
            assertThat(confirmOutcome.status()).isEqualTo(200);
            assertThat(confirmOutcome.bookingId()).isEqualTo(pendingId);
            assertThat(confirmOutcome.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);

            OperationOutcome rescheduleOutcome = outcomes.get(2);
            assertThat(rescheduleOutcome.status()).isEqualTo(409);
            assertThat(rescheduleOutcome.code()).isEqualTo("SLOT_NOT_AVAILABLE");

            List<Booking> active = activeBookings(resourceId);
            assertThat(active).hasSize(2);
            List<Booking> activeAtTarget = active.stream()
                    .filter(booking -> booking.getStartAt().equals(target))
                    .toList();
            assertThat(activeAtTarget).hasSize(1);
            assertThat(activeAtTarget.get(0).getId()).isEqualTo(pendingId);
            assertThat(activeAtTarget.get(0).getStatus()).isEqualTo(BookingStatus.CONFIRMED);

            Booking mover = reload(moverId);
            assertThat(mover.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(mover.getStartAt()).isEqualTo(moverSlot);
            assertThat(mover.getEndAt()).isEqualTo(moverSlot.plus(SLOT_DURATION));
            assertThat(mover.getPreviousStartAt()).isNull();
            assertThat(mover.getPreviousEndAt()).isNull();
            assertThat(mover.getReprogrammedAt()).isNull();
            assertThat(bookingsForResource(resourceId)).hasSize(2);
            assertNoOverlappingActiveBookings(active);
        }
    }

    @Test
    void simultaneousReschedulesToSameDestinationKeepOneWinnerAndLoserOriginal()
            throws Exception {
        Instant firstOriginal = slot(9);
        Instant secondOriginal = slot(10);
        Instant destination = slot(11);
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            UUID resourceId = createResource("Reschedule race " + iteration);
            String firstEmail = "reschedule-a-" + iteration + "@example.com";
            String secondEmail = "reschedule-b-" + iteration + "@example.com";
            UUID firstId = createConfirmed(resourceId, firstOriginal, firstEmail);
            UUID secondId = createConfirmed(resourceId, secondOriginal, secondEmail);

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

            OperationOutcome winnerOutcome = outcomes.get(winnerIndex);
            assertThat(winnerOutcome.bookingId()).isEqualTo(bookingIds[winnerIndex]);
            assertThat(winnerOutcome.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(winnerOutcome.startAt()).isEqualTo(destination);
            assertThat(winnerOutcome.previousStartAt()).isEqualTo(originalStarts[winnerIndex]);

            Booking winner = reload(bookingIds[winnerIndex]);
            assertThat(winner.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(winner.getStartAt()).isEqualTo(destination);
            assertThat(winner.getEndAt()).isEqualTo(destination.plus(SLOT_DURATION));
            assertThat(winner.getPreviousStartAt()).isEqualTo(originalStarts[winnerIndex]);
            assertThat(winner.getPreviousEndAt())
                    .isEqualTo(originalStarts[winnerIndex].plus(SLOT_DURATION));
            assertThat(winner.getReprogrammedAt()).isEqualTo(NOW);

            Booking loser = reload(bookingIds[loserIndex]);
            assertThat(loser.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(loser.getStartAt()).isEqualTo(originalStarts[loserIndex]);
            assertThat(loser.getEndAt())
                    .isEqualTo(originalStarts[loserIndex].plus(SLOT_DURATION));
            assertThat(loser.getPreviousStartAt()).isNull();
            assertThat(loser.getPreviousEndAt()).isNull();
            assertThat(loser.getReprogrammedAt()).isNull();
            assertThat(loser.getConfirmedAt()).isEqualTo(NOW);

            List<Booking> active = activeBookings(resourceId);
            assertThat(active).hasSize(2);
            List<Booking> activeAtDestination = active.stream()
                    .filter(booking -> booking.getStartAt().equals(destination))
                    .toList();
            assertThat(activeAtDestination).hasSize(1);
            assertThat(activeAtDestination.get(0).getId()).isEqualTo(bookingIds[winnerIndex]);
            assertNoOverlappingActiveBookings(active);
        }
    }

    @Test
    void concurrentTransitionsOnSameBookingEndInValidStateAndCoherentResponses()
            throws Exception {
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            verifyConfirmConfirm(iteration);
            verifyCancelCancel(iteration);
            verifyConfirmCancel(iteration);
        }
    }

    @Test
    void simultaneousCreatesForDifferentSlotsOfSameResourceBothSucceed() throws Exception {
        Instant firstSlot = slot(9);
        Instant secondSlot = slot(10);
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            UUID resourceId = createResource("Different slots " + iteration);
            String firstEmail = "different-a-" + iteration + "@example.com";
            String secondEmail = "different-b-" + iteration + "@example.com";

            List<OperationOutcome> outcomes = runConcurrently(List.of(
                    () -> createOutcome(resourceId, firstSlot, firstEmail),
                    () -> createOutcome(resourceId, secondSlot, secondEmail)));

            assertNoUnexpectedFailures(outcomes);
            assertThat(outcomes).allSatisfy(outcome -> {
                assertThat(outcome.status()).isEqualTo(201);
                assertThat(outcome.bookingStatus()).isEqualTo(BookingStatus.PENDING);
            });
            assertThat(outcomes.get(0).startAt()).isEqualTo(firstSlot);
            assertThat(outcomes.get(1).startAt()).isEqualTo(secondSlot);

            List<Booking> active = activeBookings(resourceId);
            assertThat(active).hasSize(2);
            assertThat(active)
                    .extracting(Booking::getStartAt)
                    .containsExactlyInAnyOrder(firstSlot, secondSlot);
            assertThat(active).allSatisfy(
                    booking -> assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING));
            assertNoOverlappingActiveBookings(active);
        }
    }

    @Test
    void expirationAtBoundaryRacesWithConfirmationAndNewCreatesKeepingSingleOccupant()
            throws Exception {
        Instant target = slot(10);
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            clock.setInstant(NOW);
            UUID resourceId = createResource("Boundary " + iteration);
            String oldEmail = "boundary-old-" + iteration + "@example.com";
            String firstNewEmail = "boundary-new-a-" + iteration + "@example.com";
            String secondNewEmail = "boundary-new-b-" + iteration + "@example.com";
            UUID oldBookingId = createPending(resourceId, target, oldEmail);

            clock.setInstant(EXPIRES_AT);
            List<OperationOutcome> outcomes = runConcurrently(List.of(
                    () -> confirmOutcome(oldBookingId, oldEmail),
                    () -> createOutcome(resourceId, target, firstNewEmail),
                    () -> createOutcome(resourceId, target, secondNewEmail)));

            assertNoUnexpectedFailures(outcomes);
            OperationOutcome confirmOutcome = outcomes.get(0);
            assertThat(confirmOutcome.status()).isEqualTo(409);
            assertThat(confirmOutcome.code()).isEqualTo("BOOKING_EXPIRED");

            List<OperationOutcome> createOutcomes = outcomes.subList(1, 3);
            assertThat(createOutcomes)
                    .filteredOn(outcome -> outcome.status() == 201)
                    .hasSize(1);
            assertThat(createOutcomes)
                    .filteredOn(outcome -> outcome.status() == 409
                            && "SLOT_NOT_AVAILABLE".equals(outcome.code()))
                    .hasSize(1);
            OperationOutcome winner = createOutcomes.stream()
                    .filter(outcome -> outcome.status() == 201)
                    .findFirst()
                    .orElseThrow();

            Booking oldBooking = reload(oldBookingId);
            assertThat(oldBooking.getStatus()).isEqualTo(BookingStatus.EXPIRED);
            assertThat(oldBooking.getExpiredAt()).isEqualTo(EXPIRES_AT);
            assertThat(oldBooking.getConfirmedAt()).isNull();
            assertThat(oldBooking.getCancelledAt()).isNull();

            List<Booking> active = activeBookings(resourceId);
            assertThat(active).hasSize(1);
            assertThat(active.get(0).getId()).isEqualTo(winner.bookingId());
            assertThat(active.get(0).getStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(active.get(0).getStartAt()).isEqualTo(target);
            assertThat(bookingsForResource(resourceId)).hasSize(2);
            assertNoOverlappingActiveBookings(active);
        }
    }

    @Test
    void capacityGreaterThanOneStillAllowsOnlySingleOccupantPerSlot() throws Exception {
        Instant startAt = slot(10);
        for (int iteration = 0; iteration < ITERATIONS; iteration++) {
            UUID resourceId = createResource("Capacity " + iteration, 5);
            Resource resource = inFreshReadOnlyTransaction(
                    () -> resourceRepository.findById(resourceId).orElseThrow());
            assertThat(resource.getCapacity()).isGreaterThan(1);
            String firstEmail = "capacity-a-" + iteration + "@example.com";
            String secondEmail = "capacity-b-" + iteration + "@example.com";

            List<OperationOutcome> outcomes = runConcurrently(List.of(
                    () -> createOutcome(resourceId, startAt, firstEmail),
                    () -> createOutcome(resourceId, startAt, secondEmail)));

            assertNoUnexpectedFailures(outcomes);
            assertThat(outcomes).filteredOn(outcome -> outcome.status() == 201).hasSize(1);
            assertThat(outcomes)
                    .filteredOn(outcome -> outcome.status() == 409
                            && "SLOT_NOT_AVAILABLE".equals(outcome.code()))
                    .hasSize(1);

            List<Booking> active = activeBookings(resourceId);
            assertThat(active).hasSize(1);
            assertThat(active.get(0).getStatus()).isEqualTo(BookingStatus.PENDING);
            assertThat(active.get(0).getStartAt()).isEqualTo(startAt);
            assertNoOverlappingActiveBookings(active);
        }
    }

    private void verifyConfirmConfirm(int iteration) throws Exception {
        UUID resourceId = createResource("Confirm confirm " + iteration);
        String email = "confirm-confirm-" + iteration + "@example.com";
        UUID bookingId = createPending(resourceId, slot(10), email);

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
        assertThat(activeBookings(resourceId))
                .extracting(Booking::getId)
                .containsExactly(bookingId);
    }

    private void verifyCancelCancel(int iteration) throws Exception {
        UUID resourceId = createResource("Cancel cancel " + iteration);
        String email = "cancel-cancel-" + iteration + "@example.com";
        UUID bookingId = createPending(resourceId, slot(10), email);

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
        assertThat(activeBookings(resourceId)).isEmpty();
    }

    private void verifyConfirmCancel(int iteration) throws Exception {
        UUID resourceId = createResource("Confirm cancel " + iteration);
        String email = "confirm-cancel-" + iteration + "@example.com";
        UUID bookingId = createPending(resourceId, slot(10), email);

        List<OperationOutcome> outcomes = runConcurrently(List.of(
                () -> confirmOutcome(bookingId, email),
                () -> cancelOutcome(bookingId, email)));

        assertNoUnexpectedFailures(outcomes);
        OperationOutcome confirmOutcome = outcomes.get(0);
        OperationOutcome cancelOutcome = outcomes.get(1);
        assertThat(cancelOutcome.status()).isEqualTo(200);
        assertThat(cancelOutcome.bookingStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(confirmOutcome.status()).isIn(200, 409);
        if (confirmOutcome.status() == 200) {
            assertThat(confirmOutcome.bookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
        } else {
            assertThat(confirmOutcome.code()).isEqualTo("INVALID_BOOKING_STATE");
        }

        Booking stored = reload(bookingId);
        assertThat(stored.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(stored.getCancelledAt()).isEqualTo(NOW);
        assertThat(stored.getExpiredAt()).isNull();
        assertThat(stored.getConfirmedAt())
                .isEqualTo(confirmOutcome.status() == 200 ? NOW : null);
        assertThat(activeBookings(resourceId)).isEmpty();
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

    private UUID createResource(String name) {
        return createResource(name, 1);
    }

    private UUID createResource(String name, int capacity) {
        return resourceService.create(new CreateResourceRequest(
                        name,
                        ResourceType.COURT,
                        capacity,
                        "Sede",
                        "Recurso de prueba de concurrencia",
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

    private static void assertSinglePendingEmailWinner(List<OperationOutcome> outcomes) {
        assertNoUnexpectedFailures(outcomes);
        assertThat(outcomes).filteredOn(outcome -> outcome.status() == 201).hasSize(1);
        assertThat(outcomes)
                .filteredOn(outcome -> outcome.status() == 409
                        && "PENDING_BOOKING_LIMIT_EXCEEDED".equals(outcome.code()))
                .hasSize(1);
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

    private static void assertNoOverlappingActiveBookings(List<Booking> bookings) {
        List<Booking> ordered = bookings.stream()
                .sorted(Comparator.comparing(Booking::getStartAt))
                .toList();
        for (int index = 1; index < ordered.size(); index++) {
            assertThat(ordered.get(index).getStartAt())
                    .as("active bookings must not overlap")
                    .isAfterOrEqualTo(ordered.get(index - 1).getEndAt());
        }
    }

    private Booking reload(UUID bookingId) {
        return inFreshReadOnlyTransaction(
                () -> bookingRepository.findById(bookingId).orElseThrow());
    }

    private List<Booking> activeBookings(UUID resourceId) {
        return inFreshReadOnlyTransaction(() -> bookingRepository.findOverlappingByResource(
                resourceId, ACTIVE_STATUSES, RANGE_START, RANGE_END));
    }

    private List<Booking> bookingsForResource(UUID resourceId) {
        return inFreshReadOnlyTransaction(() -> bookingRepository.findOverlappingByResource(
                resourceId, ALL_STATUSES, RANGE_START, RANGE_END));
    }

    private List<Booking> bookingsByEmail(String email) {
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        return inFreshReadOnlyTransaction(() -> bookingRepository.findAll().stream()
                .filter(booking -> booking.getEmailNormalized().equals(normalized))
                .toList());
    }

    private <T> T inFreshReadOnlyTransaction(Supplier<T> action) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setReadOnly(true);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transactionTemplate.execute(status -> action.get());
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
