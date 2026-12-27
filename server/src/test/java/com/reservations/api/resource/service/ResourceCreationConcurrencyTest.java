package com.reservations.api.resource.service;

import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import com.reservations.api.resource.domain.DuplicateResourceNameException;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.support.TestDatabaseCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class ResourceCreationConcurrencyTest {

    private static final int THREADS = 2;
    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @Autowired
    private ResourceService resourceService;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
        resourceRepository.deleteAll();
    }

    @Test
    void concurrentCreationWithSameNameStoresExactlyOneResource() throws Exception {
        CyclicBarrier startBarrier = new CyclicBarrier(THREADS);
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            Future<CreationOutcome> first = executor.submit(() -> attemptCreate("Cancha 1", startBarrier));
            Future<CreationOutcome> second = executor.submit(() -> attemptCreate("cancha 1", startBarrier));

            List<CreationOutcome> outcomes = List.of(
                    first.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS),
                    second.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS));

            assertThat(outcomes).filteredOn(CreationOutcome::success).hasSize(1);
            assertThat(outcomes).filteredOn(outcome -> !outcome.success()).hasSize(1);

            CreationOutcome duplicate = outcomes.stream()
                    .filter(outcome -> !outcome.success())
                    .findFirst()
                    .orElseThrow();
            assertThat(duplicate.failure())
                    .isInstanceOf(DuplicateResourceNameException.class);
        } finally {
            executor.shutdownNow();
        }

        assertThat(resourceRepository.count()).isEqualTo(1);
        assertThat(resourceRepository.findAll())
                .extracting(Resource::getNameNormalized)
                .containsExactly("cancha 1");
    }

    private CreationOutcome attemptCreate(String name, CyclicBarrier startBarrier) throws Exception {
        startBarrier.await(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
        try {
            resourceService.create(request(name));
            return new CreationOutcome(true, null);
        } catch (DuplicateResourceNameException ex) {
            return new CreationOutcome(false, ex);
        }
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

    private record CreationOutcome(boolean success, Throwable failure) {
    }
}
