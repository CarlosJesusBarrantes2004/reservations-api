package com.reservations.api.booking.api;

import com.jayway.jsonpath.JsonPath;
import com.reservations.api.ReservationsApiApplication;
import com.reservations.api.booking.config.BookingProperties;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.resource.service.ResourceService;
import com.reservations.api.support.MutableClock;
import com.reservations.api.support.TestDatabaseCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookingExpirationConfigIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-21T08:00:00Z");
    private static final LocalDate MONDAY = LocalDate.parse("2026-12-21");

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(NOW);
        }
    }

    @Test
    void startupFailsWhenPendingExpirationIsZero() {
        assertInvalidConfigurationFailsStartup("PT0S");
    }

    @Test
    void startupFailsWhenPendingExpirationIsNegative() {
        assertInvalidConfigurationFailsStartup("PT-1M");
    }

    private void assertInvalidConfigurationFailsStartup(String pendingExpiration) {
        String datasourceUrl = "jdbc:h2:mem:invalid-expiration-"
                + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MSSQLServer;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000";

        assertThatThrownBy(() -> {
            try (ConfigurableApplicationContext context = new SpringApplicationBuilder(
                    ReservationsApiApplication.class)
                    .web(WebApplicationType.NONE)
                    .logStartupInfo(false)
                    .run(
                            "--spring.main.banner-mode=off",
                            "--spring.datasource.url=" + datasourceUrl,
                            "--spring.datasource.driver-class-name=org.h2.Driver",
                            "--spring.datasource.username=sa",
                            "--spring.datasource.password=",
                            "--spring.jpa.hibernate.ddl-auto=none",
                            "--bookings.pending-expiration=" + pendingExpiration)) {
                fail("Application context started with invalid bookings.pending-expiration="
                        + pendingExpiration);
            }
        })
                .hasRootCauseInstanceOf(IllegalArgumentException.class)
                .hasRootCauseMessage("bookings.pending-expiration must be greater than zero");
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @Import(ClockConfiguration.class)
    class DefaultExpirationContextTest extends IntegrationTestSupport {

        @Autowired
        private BookingProperties bookingProperties;

        @Test
        void defaultConfigurationExpiresAndReleasesPendingBookingAtFiveMinutes()
                throws Exception {
            assertThat(bookingProperties.pendingExpiration()).isEqualTo(Duration.ofMinutes(5));
            UUID resourceId = createResource("Cancha Expiración Por Defecto");
            Instant startAt = slot(MONDAY, 10);
            MvcResult created = createBooking(
                    resourceId, startAt, "Cliente Default", "default@example.com")
                    .andExpect(status().isCreated())
                    .andExpect(header().exists("Location"))
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:05:00Z"))
                    .andReturn();
            UUID bookingId = bookingId(created);

            clock.setInstant(Instant.parse("2026-12-21T08:04:59Z"));
            assertSlotAvailable(resourceId, startAt, false);
            mockMvc.perform(listBookings(resourceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(bookingId.toString()))
                    .andExpect(jsonPath("$[0].status").value("PENDING"))
                    .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T08:05:00Z"))
                    .andExpect(jsonPath("$[0].expiredAt").value(nullValue()));

            clock.setInstant(Instant.parse("2026-12-21T08:05:00Z"));
            assertSlotAvailable(resourceId, startAt, true);
            mockMvc.perform(listBookings(resourceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(bookingId.toString()))
                    .andExpect(jsonPath("$[0].status").value("EXPIRED"))
                    .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T08:05:00Z"))
                    .andExpect(jsonPath("$[0].expiredAt").value("2026-12-21T08:05:00Z"));

            Booking expired = reload(bookingId);
            assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
            assertThat(expired.getExpiresAt()).isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));
            assertThat(expired.getExpiredAt()).isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));

            createBooking(resourceId, startAt, "Nuevo Cliente", "replacement@example.com")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:10:00Z"));
        }
    }

    @Nested
    @SpringBootTest(properties = "bookings.pending-expiration=PT1M")
    @AutoConfigureMockMvc
    @Import(ClockConfiguration.class)
    class OneMinuteExpirationContextTest extends IntegrationTestSupport {

        @Autowired
        private BookingProperties bookingProperties;

        @Test
        void oneMinuteConfigurationExpiresAndReleasesPendingBookingAtOneMinute()
                throws Exception {
            assertThat(bookingProperties.pendingExpiration()).isEqualTo(Duration.ofMinutes(1));
            UUID resourceId = createResource("Cancha Expiración Un Minuto");
            Instant startAt = slot(MONDAY, 10);
            MvcResult created = createBooking(
                    resourceId, startAt, "Cliente Un Minuto", "one-minute@example.com")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:01:00Z"))
                    .andReturn();
            UUID bookingId = bookingId(created);

            clock.setInstant(Instant.parse("2026-12-21T08:00:59Z"));
            assertSlotAvailable(resourceId, startAt, false);
            mockMvc.perform(listBookings(resourceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].status").value("PENDING"))
                    .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T08:01:00Z"));

            clock.setInstant(Instant.parse("2026-12-21T08:01:00Z"));
            assertSlotAvailable(resourceId, startAt, true);
            mockMvc.perform(listBookings(resourceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].id").value(bookingId.toString()))
                    .andExpect(jsonPath("$[0].status").value("EXPIRED"))
                    .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T08:01:00Z"))
                    .andExpect(jsonPath("$[0].expiredAt").value("2026-12-21T08:01:00Z"));

            Booking expired = reload(bookingId);
            assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
            assertThat(expired.getExpiresAt()).isEqualTo(Instant.parse("2026-12-21T08:01:00Z"));
            assertThat(expired.getExpiredAt()).isEqualTo(Instant.parse("2026-12-21T08:01:00Z"));

            confirm(bookingId, "one-minute@example.com")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));
        }

        @Test
        void configuredDurationIsCappedAtSlotStart() throws Exception {
            clock.setInstant(Instant.parse("2026-12-21T09:59:30Z"));
            UUID resourceId = createResource("Cancha Expiración Acotada Un Minuto");
            Instant startAt = slot(MONDAY, 10);
            MvcResult created = createBooking(
                    resourceId, startAt, "Cliente Tope", "cap-one-minute@example.com")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.expiresAt").value("2026-12-21T10:00:00Z"))
                    .andReturn();
            UUID bookingId = bookingId(created);

            clock.setInstant(Instant.parse("2026-12-21T09:59:59Z"));
            assertSlotAvailable(resourceId, startAt, false);
            mockMvc.perform(listBookings(resourceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].status").value("PENDING"))
                    .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T10:00:00Z"));

            clock.setInstant(startAt);
            mockMvc.perform(listBookings(resourceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(bookingId.toString()))
                    .andExpect(jsonPath("$[0].status").value("EXPIRED"))
                    .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T10:00:00Z"))
                    .andExpect(jsonPath("$[0].expiredAt").value("2026-12-21T10:00:00Z"));

            assertThat(reload(bookingId).getExpiredAt()).isEqualTo(startAt);
        }
    }

    @Nested
    @SpringBootTest
    @AutoConfigureMockMvc
    @Import(ClockConfiguration.class)
    class RuntimePropertyChangeContextTest extends IntegrationTestSupport {

        @MockitoBean
        private BookingProperties bookingProperties;

        private final AtomicReference<Duration> configuredExpiration =
                new AtomicReference<>(Duration.ofMinutes(1));

        @BeforeEach
        void stubBookingProperties() {
            configuredExpiration.set(Duration.ofMinutes(1));
            when(bookingProperties.pendingExpiration())
                    .thenAnswer(invocation -> configuredExpiration.get());
        }

        @Test
        void existingPendingBookingKeepsCreationExpirationWhenPropertiesChange()
                throws Exception {
            UUID resourceId = createResource("Cancha Cambio Propiedades");
            Instant firstStart = slot(MONDAY, 10);
            MvcResult created = createBooking(
                    resourceId, firstStart, "Cliente Fijo", "fixed-pending@example.com")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:01:00Z"))
                    .andReturn();
            UUID firstBookingId = bookingId(created);

            configuredExpiration.set(Duration.ofMinutes(10));
            Instant secondStart = slot(MONDAY, 11);
            MvcResult secondCreated = createBooking(
                    resourceId, secondStart, "Cliente Nuevo", "new-pending@example.com")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:10:00Z"))
                    .andReturn();
            UUID secondBookingId = bookingId(secondCreated);

            assertThat(reload(firstBookingId).getExpiresAt())
                    .isEqualTo(Instant.parse("2026-12-21T08:01:00Z"));
            assertThat(reload(secondBookingId).getExpiresAt())
                    .isEqualTo(Instant.parse("2026-12-21T08:10:00Z"));

            clock.setInstant(Instant.parse("2026-12-21T08:01:00Z"));
            assertSlotAvailable(resourceId, firstStart, true);
            assertSlotAvailable(resourceId, secondStart, false);
            mockMvc.perform(listBookings(resourceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(2)))
                    .andExpect(jsonPath("$[0].id").value(firstBookingId.toString()))
                    .andExpect(jsonPath("$[0].status").value("EXPIRED"))
                    .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T08:01:00Z"))
                    .andExpect(jsonPath("$[0].expiredAt").value("2026-12-21T08:01:00Z"))
                    .andExpect(jsonPath("$[1].id").value(secondBookingId.toString()))
                    .andExpect(jsonPath("$[1].status").value("PENDING"))
                    .andExpect(jsonPath("$[1].expiresAt").value("2026-12-21T08:10:00Z"))
                    .andExpect(jsonPath("$[1].expiredAt").value(nullValue()));
        }

        @Test
        void existingConfirmedBookingIsNotAlteredWhenPropertiesChange() throws Exception {
            UUID resourceId = createResource("Cancha Confirmada Sin Cambio");
            Instant startAt = slot(MONDAY, 10);
            MvcResult created = createBooking(
                    resourceId, startAt, "Cliente Confirmado", "confirmed-fixed@example.com")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:01:00Z"))
                    .andReturn();
            UUID bookingId = bookingId(created);
            confirm(bookingId, "confirmed-fixed@example.com")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CONFIRMED"))
                    .andExpect(jsonPath("$.confirmedAt").value("2026-12-21T08:00:00Z"));

            configuredExpiration.set(Duration.ofMinutes(10));
            clock.setInstant(Instant.parse("2026-12-21T08:11:00Z"));

            mockMvc.perform(listBookings(resourceId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$", hasSize(1)))
                    .andExpect(jsonPath("$[0].id").value(bookingId.toString()))
                    .andExpect(jsonPath("$[0].status").value("CONFIRMED"))
                    .andExpect(jsonPath("$[0].startAt").value("2026-12-21T10:00:00Z"))
                    .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T08:01:00Z"))
                    .andExpect(jsonPath("$[0].expiredAt").value(nullValue()))
                    .andExpect(jsonPath("$[0].confirmedAt").value("2026-12-21T08:00:00Z"));

            Booking persisted = reload(bookingId);
            assertThat(persisted.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
            assertThat(persisted.getExpiresAt()).isEqualTo(Instant.parse("2026-12-21T08:01:00Z"));
            assertThat(persisted.getExpiredAt()).isNull();
            assertThat(persisted.getConfirmedAt()).isEqualTo(NOW);
            assertThat(persisted.getStartAt()).isEqualTo(startAt);
        }
    }

    abstract static class IntegrationTestSupport {

        @Autowired
        protected MockMvc mockMvc;

        @Autowired
        protected MutableClock clock;

        @Autowired
        protected ResourceService resourceService;

        @Autowired
        protected ResourceRepository resourceRepository;

        @Autowired
        protected BookingRepository bookingRepository;

        @Autowired
        protected JdbcTemplate jdbcTemplate;

        @BeforeEach
        void resetDatabaseAndClock() {
            clock.setInstant(NOW);
            new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
            resourceRepository.deleteAll();
        }

        protected UUID createResource(String name) {
            return resourceService.create(new CreateResourceRequest(
                            name,
                            ResourceType.COURT,
                            5,
                            "Sede",
                            "Recurso de prueba",
                            "UTC",
                            60,
                            0,
                            allDaysSchedule()))
                    .id();
        }

        protected ResultActions createBooking(
                UUID resourceId,
                Instant startAt,
                String clientName,
                String email) throws Exception {
            return mockMvc.perform(post("/api/v1/bookings")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {
                              "resourceId": "%s",
                              "startAt": "%s",
                              "clientName": "%s",
                              "email": "%s"
                            }
                            """.formatted(resourceId, startAt, clientName, email)));
        }

        protected ResultActions confirm(UUID bookingId, String email) throws Exception {
            return mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", bookingId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\"}"));
        }

        protected RequestBuilder listBookings(UUID resourceId) {
            return get("/api/v1/resources/{resourceId}/bookings", resourceId)
                    .param("from", MONDAY.toString())
                    .param("to", MONDAY.toString());
        }

        protected void assertSlotAvailable(UUID resourceId, Instant startAt, boolean expected)
                throws Exception {
            MvcResult result = mockMvc.perform(get(
                            "/api/v1/resources/{resourceId}/availability", resourceId)
                            .param("from", MONDAY.toString())
                            .param("to", MONDAY.toString()))
                    .andExpect(status().isOk())
                    .andReturn();
            String body = result.getResponse().getContentAsString();
            List<String> starts = JsonPath.read(body, "$.slots[*].startAt");
            int index = starts.indexOf(startAt.toString());
            assertThat(index).as("slot %s must be present in availability", startAt)
                    .isNotNegative();
            Boolean available = JsonPath.read(body, "$.slots[" + index + "].available");
            assertThat(available).as("availability of slot %s", startAt).isEqualTo(expected);
        }

        protected Booking reload(UUID bookingId) {
            return bookingRepository.findById(bookingId).orElseThrow();
        }

        protected static UUID bookingId(MvcResult result) throws Exception {
            return UUID.fromString(JsonPath.read(
                    result.getResponse().getContentAsString(), "$.id"));
        }

        private static List<ScheduleWindowRequest> allDaysSchedule() {
            return Arrays.stream(DayOfWeek.values())
                    .map(day -> new ScheduleWindowRequest(
                            day, LocalTime.of(9, 0), LocalTime.of(12, 0)))
                    .toList();
        }

        protected static Instant slot(LocalDate date, int hour) {
            return date.atTime(hour, 0).toInstant(ZoneOffset.UTC);
        }
    }
}
