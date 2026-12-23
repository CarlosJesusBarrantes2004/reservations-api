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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ResourceDeactivationConcurrencyTest {

    private static final int ITERATIONS = 20;
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final List<BookingStatus> BLOCKING_STATUSES =
            List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);

    @Autowired
    private ResourceService resourceService;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void cleanDatabase() {
        bookingRepository.deleteAll();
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
                        resourceId, BLOCKING_STATUSES, Instant.now());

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
            Instant now = Instant.now();
            Instant startAt = now.plus(1, ChronoUnit.HOURS);
            String email = "client-" + UUID.randomUUID() + "@example.com";
            bookingRepository.saveAndFlush(new Booking(
                    resource,
                    startAt,
                    startAt.plus(1, ChronoUnit.HOURS),
                    "Client",
                    email,
                    email,
                    null,
                    null,
                    Duration.ofMinutes(5),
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
