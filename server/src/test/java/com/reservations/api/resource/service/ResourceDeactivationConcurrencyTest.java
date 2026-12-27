package com.reservations.api.resource.service;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ResourceResponse;
import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceHasFutureBookingsException;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.support.MutableClock;
import com.reservations.api.support.TestDatabaseCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ResourceDeactivationConcurrencyTest {

    private static final int ITERATIONS = 20;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Duration SLOT_DURATION = Duration.ofHours(1);
    private static final Duration PENDING_EXPIRATION = Duration.ofMinutes(5);
    private static final Instant NOW = Instant.parse("2026-12-21T08:00:00Z");
    private static final List<BookingStatus> BLOCKING_STATUSES =
            List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(NOW);
        }
    }

    @Autowired
    private ResourceService resourceService;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private BookingRepository bookingRepository;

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
    void deactivationAndBookingCreationNeverLeaveInactiveResourceWithFutureBooking() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int iteration = 0; iteration < ITERATIONS; iteration++) {
                UUID resourceId = resourceService.create(request("Cancha " + iteration)).id();
                CyclicBarrier startBarrier = new CyclicBarrier(2);

                Future<DeactivationOutcome> deactivation = executor.submit(
                        () -> attemptDeactivation(resourceId, startBarrier));
                Future<Boolean> booking = executor.submit(
                        () -> attemptBooking(resourceId, startBarrier));

                DeactivationOutcome outcome = deactivation.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
                boolean bookingCreated = booking.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

                Resource resource = resourceRepository.findById(resourceId).orElseThrow();
                boolean hasFutureBooking = bookingRepository.existsBlockingFuture(
                        resourceId, BLOCKING_STATUSES, clock.instant());

                assertThat(!(!resource.isActive() && hasFutureBooking))
                        .as("iteration %d: inactive resource must not have future bookings "
                                        + "(outcome=%s, bookingCreated=%s)",
                                iteration, outcome, bookingCreated)
                        .isTrue();

                if (outcome == DeactivationOutcome.DEACTIVATED) {
                    assertThat(resource.isActive()).isFalse();
                    assertThat(bookingCreated).isFalse();
                } else {
                    assertThat(resource.isActive()).isTrue();
                    assertThat(bookingCreated).isTrue();
                }
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void simultaneousDeactivationsAreIdempotent() throws Exception {
        UUID resourceId = resourceService.create(request("Cancha simultánea")).id();
        CyclicBarrier startBarrier = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<ResourceResponse> first = executor.submit(() -> deactivate(resourceId, startBarrier));
            Future<ResourceResponse> second = executor.submit(() -> deactivate(resourceId, startBarrier));

            ResourceResponse firstResponse = first.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            ResourceResponse secondResponse = second.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);

            assertThat(firstResponse.active()).isFalse();
            assertThat(secondResponse.active()).isFalse();
            assertThat(firstResponse.deactivatedAt()).isNotNull();
            assertThat(secondResponse.deactivatedAt()).isNotNull();

            Resource reloaded = resourceRepository.findById(resourceId).orElseThrow();
            assertThat(reloaded.isActive()).isFalse();
            Instant storedDeactivatedAt = reloaded.getDeactivatedAt();
            assertThat(storedDeactivatedAt).isNotNull();
            assertThat(List.of(firstResponse.deactivatedAt(), secondResponse.deactivatedAt()))
                    .contains(storedDeactivatedAt);
            assertThat(Duration.between(firstResponse.deactivatedAt(), storedDeactivatedAt).abs())
                    .isLessThanOrEqualTo(Duration.ofNanos(1_000));
            assertThat(Duration.between(secondResponse.deactivatedAt(), storedDeactivatedAt).abs())
                    .isLessThanOrEqualTo(Duration.ofNanos(1_000));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void expiredPendingBookingIsExpiredAndDoesNotBlockDeactivation() {
        Instant bookingCreatedAt = NOW.minus(Duration.ofMinutes(10));
        clock.setInstant(bookingCreatedAt);
        UUID resourceId = resourceService.create(request("Cancha con bloqueo vencido")).id();
        UUID bookingId = createBooking(
                resourceId, NOW.plus(SLOT_DURATION), bookingCreatedAt, PENDING_EXPIRATION, false);
        clock.setInstant(NOW);

        ResourceResponse response = resourceService.deactivate(resourceId);

        assertThat(response.active()).isFalse();
        assertThat(response.deactivatedAt()).isEqualTo(NOW);
        Resource resource = inFreshReadOnlyTransaction(
                () -> resourceRepository.findById(resourceId).orElseThrow());
        assertThat(resource.isActive()).isFalse();
        assertThat(resource.getDeactivatedAt()).isEqualTo(NOW);

        Booking booking = inFreshReadOnlyTransaction(
                () -> bookingRepository.findById(bookingId).orElseThrow());
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(booking.getStartAt()).isEqualTo(NOW.plus(SLOT_DURATION));
        assertThat(booking.getExpiresAt()).isEqualTo(bookingCreatedAt.plus(PENDING_EXPIRATION));
        assertThat(booking.getExpiredAt()).isEqualTo(NOW);
        assertThat(booking.getConfirmedAt()).isNull();
        assertThat(booking.getCancelledAt()).isNull();
        assertThat(booking.getOccupancyKey()).isEqualTo("#" + bookingId);
        assertThat(booking.getPendingEmailKey()).isEqualTo("#" + bookingId);
        assertThat(inFreshReadOnlyTransaction(() -> bookingRepository.existsBlockingFuture(
                resourceId, BLOCKING_STATUSES, NOW))).isFalse();
    }

    @Test
    void pendingBookingStartingExactlyAtNowIsExpiredAndDoesNotBlockDeactivation() {
        Instant bookingCreatedAt = NOW.minus(Duration.ofHours(1));
        clock.setInstant(bookingCreatedAt);
        UUID resourceId = resourceService.create(request("Cancha con bloqueo en borde")).id();
        UUID bookingId = createBooking(
                resourceId, NOW, bookingCreatedAt, Duration.ofHours(2), false);
        clock.setInstant(NOW);

        ResourceResponse response = resourceService.deactivate(resourceId);

        assertThat(response.active()).isFalse();
        assertThat(response.deactivatedAt()).isEqualTo(NOW);
        Resource resource = inFreshReadOnlyTransaction(
                () -> resourceRepository.findById(resourceId).orElseThrow());
        assertThat(resource.isActive()).isFalse();
        assertThat(resource.getDeactivatedAt()).isEqualTo(NOW);

        Booking booking = inFreshReadOnlyTransaction(
                () -> bookingRepository.findById(bookingId).orElseThrow());
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(booking.getStartAt()).isEqualTo(NOW);
        assertThat(booking.getEndAt()).isEqualTo(NOW.plus(SLOT_DURATION));
        assertThat(booking.getExpiresAt()).isEqualTo(NOW);
        assertThat(booking.getExpiredAt()).isEqualTo(NOW);
        assertThat(booking.getConfirmedAt()).isNull();
        assertThat(booking.getCancelledAt()).isNull();
        assertThat(booking.getOccupancyKey()).isEqualTo("#" + bookingId);
        assertThat(booking.getPendingEmailKey()).isEqualTo("#" + bookingId);
        assertThat(inFreshReadOnlyTransaction(() -> bookingRepository.existsBlockingFuture(
                resourceId, BLOCKING_STATUSES, NOW))).isFalse();
    }

    @Test
    void confirmedBookingStartingExactlyAtNowDoesNotBlockDeactivation() {
        Instant bookingCreatedAt = NOW.minus(Duration.ofHours(1));
        clock.setInstant(bookingCreatedAt);
        UUID resourceId = resourceService.create(request("Cancha con reserva en borde")).id();
        UUID bookingId = createBooking(resourceId, NOW, bookingCreatedAt, PENDING_EXPIRATION, true);
        clock.setInstant(NOW);

        ResourceResponse response = resourceService.deactivate(resourceId);

        assertThat(response.active()).isFalse();
        assertThat(response.deactivatedAt()).isEqualTo(NOW);
        Resource resource = inFreshReadOnlyTransaction(
                () -> resourceRepository.findById(resourceId).orElseThrow());
        assertThat(resource.isActive()).isFalse();
        assertThat(resource.getDeactivatedAt()).isEqualTo(NOW);

        Booking booking = inFreshReadOnlyTransaction(
                () -> bookingRepository.findById(bookingId).orElseThrow());
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(booking.getStartAt()).isEqualTo(NOW);
        assertThat(booking.getEndAt()).isEqualTo(NOW.plus(SLOT_DURATION));
        assertThat(booking.getConfirmedAt()).isEqualTo(bookingCreatedAt);
        assertThat(booking.getExpiredAt()).isNull();
        assertThat(booking.getCancelledAt()).isNull();
        assertThat(inFreshReadOnlyTransaction(() -> bookingRepository.existsBlockingFuture(
                resourceId, BLOCKING_STATUSES, NOW))).isFalse();
    }

    private UUID createBooking(
            UUID resourceId,
            Instant startAt,
            Instant createdAt,
            Duration pendingExpiration,
            boolean confirm) {
        return inNewTransaction(() -> {
            Resource resource = resourceRepository.findByIdForUpdate(resourceId).orElseThrow();
            String email = "client-" + UUID.randomUUID() + "@example.com";
            Booking booking = new Booking(
                    resource,
                    startAt,
                    startAt.plus(SLOT_DURATION),
                    "Client",
                    email,
                    email,
                    null,
                    null,
                    pendingExpiration,
                    createdAt);
            if (confirm) {
                booking.confirm(createdAt);
            }
            return bookingRepository.saveAndFlush(booking).getId();
        });
    }

    private <T> T inNewTransaction(Supplier<T> action) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transactionTemplate.execute(status -> action.get());
    }

    private <T> T inFreshReadOnlyTransaction(Supplier<T> action) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setReadOnly(true);
        transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return transactionTemplate.execute(status -> action.get());
    }

    private DeactivationOutcome attemptDeactivation(UUID resourceId, CyclicBarrier startBarrier)
            throws Exception {
        startBarrier.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        try {
            resourceService.deactivate(resourceId);
            return DeactivationOutcome.DEACTIVATED;
        } catch (ResourceHasFutureBookingsException ex) {
            return DeactivationOutcome.CONFLICT;
        }
    }

    /**
     * Follows the locking contract: acquire the resource row lock before inserting the booking,
     * so deactivation and booking creation serialize. If the resource is already inactive the
     * booking is not created (CA-9.6).
     */
    private boolean attemptBooking(UUID resourceId, CyclicBarrier startBarrier) throws Exception {
        startBarrier.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        Boolean created = transactionTemplate.execute(status -> {
            Resource resource = resourceRepository.findByIdForUpdate(resourceId).orElseThrow();
            if (!resource.isActive()) {
                return false;
            }
            Instant now = clock.instant();
            Instant startAt = now.plus(SLOT_DURATION);
            String email = "client-" + UUID.randomUUID() + "@example.com";
            bookingRepository.saveAndFlush(new Booking(
                    resource,
                    startAt,
                    startAt.plus(SLOT_DURATION),
                    "Client",
                    email,
                    email,
                    null,
                    null,
                    PENDING_EXPIRATION,
                    now));
            return true;
        });
        return Boolean.TRUE.equals(created);
    }

    private ResourceResponse deactivate(UUID resourceId, CyclicBarrier startBarrier) throws Exception {
        startBarrier.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        return resourceService.deactivate(resourceId);
    }

    private static CreateResourceRequest request(String name) {
        return new CreateResourceRequest(
                name,
                ResourceType.COURT,
                10,
                "Sede Norte",
                "Cancha de fútbol 5",
                "America/Argentina/Buenos_Aires",
                60,
                10,
                List.of(new ScheduleWindowRequest(
                        DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))));
    }

    private enum DeactivationOutcome {
        DEACTIVATED,
        CONFLICT
    }
}
