package com.reservations.api.booking.service;

import com.reservations.api.booking.api.dto.AvailabilityResponse;
import com.reservations.api.booking.api.dto.BookingResponse;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.resource.service.ResourceService;
import com.reservations.api.support.MutableClock;
import com.reservations.api.support.TestDatabaseCleaner;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("performance")
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class BookingPerformanceTest {

    private static final int BOOKINGS = 1_000;
    private static final int DAYS = 31;
    private static final int SLOTS_PER_DAY = 36;
    private static final int SLOT_MINUTES = 15;
    private static final int WARMUP_RUNS = 2;
    private static final int MEASURED_RUNS = 3;
    private static final long MAX_RESPONSE_NANOS = Duration.ofMillis(500).toNanos();
    private static final Instant NOW = Instant.parse("2026-12-21T08:00:00Z");
    private static final Instant CREATED_AT = NOW.minus(Duration.ofDays(1));
    private static final Instant BOOKED_AT = CREATED_AT.plusSeconds(1);
    private static final LocalDate RANGE_START = LocalDate.parse("2026-12-21");
    private static final LocalDate RANGE_END = RANGE_START.plusDays(DAYS - 1);
    private static final Instant RANGE_START_INSTANT =
            RANGE_START.atStartOfDay(ZoneOffset.UTC).toInstant();
    private static final Instant RANGE_END_INSTANT =
            RANGE_END.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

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
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private MutableClock clock;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @PersistenceContext
    private EntityManager entityManager;

    @BeforeEach
    void cleanDatabase() {
        clock.setInstant(NOW);
        new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
        resourceRepository.deleteAll();
    }

    @Test
    void availabilityAndListByResourceStayUnder500MsWithoutNPlusOneWithOneThousandBookings()
            throws SQLException {
        UUID resourceId = createResource();
        seedConfirmedBookings(resourceId);

        assertThat(bookingRepository.count()).isEqualTo(BOOKINGS);
        assertBookingIndexesExist();

        for (int run = 0; run < WARMUP_RUNS; run++) {
            assertThat(bookingService.availability(resourceId, RANGE_START, RANGE_END).slots())
                    .hasSize(DAYS * SLOTS_PER_DAY);
            assertThat(bookingService.listByResource(resourceId, RANGE_START, RANGE_END))
                    .hasSize(BOOKINGS);
        }

        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        List<Long> availabilityNanos = new ArrayList<>();
        AvailabilityResponse availability = null;
        long maxAvailabilityQueries = 0;
        for (int run = 0; run < MEASURED_RUNS; run++) {
            statistics.clear();
            long startedAt = System.nanoTime();
            availability = bookingService.availability(resourceId, RANGE_START, RANGE_END);
            availabilityNanos.add(System.nanoTime() - startedAt);
            maxAvailabilityQueries = Math.max(
                    maxAvailabilityQueries, statistics.getPrepareStatementCount());
        }

        assertThat(availability.slots()).hasSize(DAYS * SLOTS_PER_DAY);
        assertThat(availability.slots().stream().filter(slot -> !slot.available()).count())
                .isEqualTo(BOOKINGS);
        assertThat(maxAvailabilityQueries)
                .as("availability no debe hacer N+1 con %d reservas", BOOKINGS)
                .isLessThanOrEqualTo(4);
        assertMedianBelow500Ms("availability", availabilityNanos);

        List<Long> listNanos = new ArrayList<>();
        List<BookingResponse> bookings = null;
        long maxListQueries = 0;
        for (int run = 0; run < MEASURED_RUNS; run++) {
            statistics.clear();
            long startedAt = System.nanoTime();
            bookings = bookingService.listByResource(resourceId, RANGE_START, RANGE_END);
            listNanos.add(System.nanoTime() - startedAt);
            maxListQueries = Math.max(maxListQueries, statistics.getPrepareStatementCount());
        }

        assertThat(bookings).hasSize(BOOKINGS);
        assertThat(bookings)
                .extracting(BookingResponse::status)
                .containsOnly(BookingStatus.CONFIRMED);
        assertThat(maxListQueries)
                .as("listByResource no debe hacer N+1 con %d reservas", BOOKINGS)
                .isLessThanOrEqualTo(4);
        assertMedianBelow500Ms("listByResource", listNanos);

        String rangePlan = jdbcTemplate.queryForObject(
                """
                EXPLAIN SELECT id
                FROM bookings
                WHERE resource_id = ?
                  AND status IN ('PENDING', 'CONFIRMED')
                  AND start_at < ?
                  AND end_at > ?
                ORDER BY start_at ASC, id ASC
                """,
                String.class,
                resourceId,
                Timestamp.from(RANGE_END_INSTANT),
                Timestamp.from(RANGE_START_INSTANT));
        assertThat(rangePlan.toUpperCase(Locale.ROOT))
                .as("plan de consulta de rango: %s", rangePlan)
                .containsAnyOf("IX_BOOKINGS_RESOURCE_START", "IX_BOOKINGS_RESOURCE_STATUS_START");

        String expirationPlan = jdbcTemplate.queryForObject(
                """
                EXPLAIN SELECT id
                FROM bookings
                WHERE resource_id = ?
                  AND status = 'PENDING'
                  AND expires_at <= ?
                ORDER BY start_at ASC, id ASC
                """,
                String.class,
                resourceId,
                Timestamp.from(NOW));
        assertThat(expirationPlan.toUpperCase(Locale.ROOT))
                .as("plan de expiración perezosa: %s", expirationPlan)
                .contains("IX_BOOKINGS_RESOURCE_STATUS_EXPIRES");
    }

    private UUID createResource() {
        List<ScheduleWindowRequest> schedule = Arrays.stream(DayOfWeek.values())
                .map(day -> new ScheduleWindowRequest(
                        day, LocalTime.of(9, 0), LocalTime.of(18, 0)))
                .toList();
        return resourceService.create(new CreateResourceRequest(
                        "Cancha Rendimiento",
                        ResourceType.COURT,
                        1,
                        null,
                        null,
                        "UTC",
                        SLOT_MINUTES,
                        0,
                        schedule))
                .id();
    }

    private void seedConfirmedBookings(UUID resourceId) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.executeWithoutResult(status -> {
            Resource resource = resourceRepository.findById(resourceId).orElseThrow();
            for (int index = 0; index < BOOKINGS; index++) {
                int dayOffset = index % DAYS;
                int slotIndex = index / DAYS;
                Instant startAt = RANGE_START.plusDays(dayOffset)
                        .atStartOfDay(ZoneOffset.UTC)
                        .toInstant()
                        .plus(Duration.ofHours(9))
                        .plus(Duration.ofMinutes((long) slotIndex * SLOT_MINUTES));
                String email = "client-" + index + "@example.com";
                Booking booking = new Booking(
                        resource,
                        startAt,
                        startAt.plus(Duration.ofMinutes(SLOT_MINUTES)),
                        "Client " + index,
                        email,
                        email,
                        null,
                        null,
                        Duration.ofMinutes(5),
                        CREATED_AT);
                booking.confirm(BOOKED_AT);
                entityManager.persist(booking);
            }
        });
    }

    private void assertBookingIndexesExist() throws SQLException {
        Set<String> indexes = new HashSet<>();
        try (Connection connection = dataSource.getConnection();
             ResultSet resultSet = connection.getMetaData()
                     .getIndexInfo(null, null, "BOOKINGS", false, false)) {
            while (resultSet.next()) {
                String indexName = resultSet.getString("INDEX_NAME");
                if (indexName != null) {
                    indexes.add(indexName.toUpperCase(Locale.ROOT));
                }
            }
        }
        assertThat(indexes).contains(
                "IX_BOOKINGS_RESOURCE_START",
                "IX_BOOKINGS_RESOURCE_STATUS_START",
                "IX_BOOKINGS_RESOURCE_STATUS_EXPIRES");
    }

    private static void assertMedianBelow500Ms(String operation, List<Long> samples) {
        List<Long> sorted = samples.stream().sorted().toList();
        long medianNanos = sorted.get(sorted.size() / 2);
        assertThat(medianNanos)
                .as("%s mediana de %d ejecuciones: %.2f ms (muestras ms: %s)",
                        operation,
                        samples.size(),
                        medianNanos / 1_000_000.0,
                        samples.stream()
                                .map(nanos -> String.format(Locale.ROOT, "%.2f", nanos / 1_000_000.0))
                                .toList())
                .isLessThan(MAX_RESPONSE_NANOS);
    }
}
