package com.reservations.api.booking.api;

import com.jayway.jsonpath.JsonPath;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingSlotMatcher;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.repository.BookingRepository;
import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.Slot;
import com.reservations.api.resource.domain.SlotGenerator;
import com.reservations.api.resource.repository.ResourceRepository;
import com.reservations.api.resource.service.ResourceService;
import com.reservations.api.support.MutableClock;
import com.reservations.api.support.TestDatabaseCleaner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BookingDstIntegrationTest {

    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    private static final LocalDate SPRING_FORWARD_DATE = LocalDate.of(2026, 3, 8);
    private static final LocalDate FALL_BACK_DATE = LocalDate.of(2026, 11, 1);
    private static final Instant SPRING_CLOCK = Instant.parse("2026-03-07T12:00:00Z");
    private static final Instant FALL_CLOCK = Instant.parse("2026-10-31T12:00:00Z");
    private static final Instant SPRING_RESCHEDULE_CLOCK = Instant.parse("2026-02-28T12:00:00Z");
    private static final Instant FALL_RESCHEDULE_CLOCK = Instant.parse("2026-10-24T12:00:00Z");

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(SPRING_CLOCK);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MutableClock clock;

    @Autowired
    private ResourceService resourceService;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void resetDatabaseAndClock() {
        clock.setInstant(SPRING_CLOCK);
        new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
        resourceRepository.deleteAll();
    }

    @Test
    void springForwardAvailabilityAndCreationUseUtcAndRejectNonexistentLocalTime()
            throws Exception {
        clock.setInstant(SPRING_CLOCK);
        UUID resourceId = createNewYorkSundayResource(
                "Cancha DST Primavera", LocalTime.of(1, 30), LocalTime.of(3, 30));
        Instant validStart = Instant.parse("2026-03-08T06:30:00Z");
        Instant laterValidStart = Instant.parse("2026-03-08T07:00:00Z");
        // With the pre-transition offset, 02:30 local would be 07:30Z; that local time does not exist.
        Instant gapEquivalent = Instant.parse("2026-03-08T07:30:00Z");

        assertThat(matchSlot(resourceId, validStart)).isPresent();
        assertThat(matchSlot(resourceId, laterValidStart)).isPresent();
        assertThat(matchSlot(resourceId, gapEquivalent)).isEmpty();

        MvcResult availabilityResult = mockMvc.perform(get(
                        "/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-03-07")
                        .param("to", "2026-03-08"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceId").value(resourceId.toString()))
                .andExpect(jsonPath("$.from").value("2026-03-07"))
                .andExpect(jsonPath("$.to").value("2026-03-08"))
                .andExpect(jsonPath("$.slots", hasSize(2)))
                .andReturn();
        assertAvailabilityMatchesGenerator(
                availabilityResult,
                resourceId,
                SPRING_FORWARD_DATE,
                List.of("2026-03-08T06:30:00Z", "2026-03-08T07:00:00Z"),
                List.of("2026-03-08T07:00:00Z", "2026-03-08T07:30:00Z"));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, validStart, "Cliente Primavera", "spring@example.com")))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.startAt").value("2026-03-08T06:30:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-03-08T07:00:00Z"))
                .andExpect(jsonPath("$.expiresAt").value("2026-03-07T12:05:00Z"));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, gapEquivalent, "Cliente Gap", "gap@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("startAt")));

        assertThat(bookingRepository.count()).isEqualTo(1);
        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-03-08")
                        .param("to", "2026-03-08"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots", hasSize(2)))
                .andExpect(jsonPath("$.slots[0].startAt").value("2026-03-08T06:30:00Z"))
                .andExpect(jsonPath("$.slots[0].endAt").value("2026-03-08T07:00:00Z"))
                .andExpect(jsonPath("$.slots[0].available").value(false))
                .andExpect(jsonPath("$.slots[1].startAt").value("2026-03-08T07:00:00Z"))
                .andExpect(jsonPath("$.slots[1].endAt").value("2026-03-08T07:30:00Z"))
                .andExpect(jsonPath("$.slots[1].available").value(true));
    }

    @Test
    void fallBackAvailabilityAndCreationAcceptOnlyFirstRepeatedLocalOccurrence()
            throws Exception {
        clock.setInstant(FALL_CLOCK);
        UUID resourceId = createNewYorkSundayResource(
                "Cancha DST Otoño", LocalTime.of(1, 0), LocalTime.of(2, 30));
        Instant firstOccurrence = Instant.parse("2026-11-01T05:30:00Z");
        Instant secondOccurrence = Instant.parse("2026-11-01T06:30:00Z");

        assertThat(matchSlot(resourceId, firstOccurrence)).isPresent();
        assertThat(matchSlot(resourceId, secondOccurrence)).isEmpty();

        MvcResult availabilityResult = mockMvc.perform(get(
                        "/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-10-31")
                        .param("to", "2026-11-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceId").value(resourceId.toString()))
                .andExpect(jsonPath("$.from").value("2026-10-31"))
                .andExpect(jsonPath("$.to").value("2026-11-01"))
                .andExpect(jsonPath("$.slots", hasSize(3)))
                .andReturn();
        assertAvailabilityMatchesGenerator(
                availabilityResult,
                resourceId,
                FALL_BACK_DATE,
                List.of(
                        "2026-11-01T05:00:00Z",
                        "2026-11-01T05:30:00Z",
                        "2026-11-01T07:00:00Z"),
                List.of(
                        "2026-11-01T05:30:00Z",
                        "2026-11-01T06:00:00Z",
                        "2026-11-01T07:30:00Z"));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId,
                                firstOccurrence,
                                "Cliente Primera Ocurrencia",
                                "first@example.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.startAt").value("2026-11-01T05:30:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-11-01T06:00:00Z"))
                .andExpect(jsonPath("$.expiresAt").value("2026-10-31T12:05:00Z"));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId,
                                secondOccurrence,
                                "Cliente Segunda Ocurrencia",
                                "second@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("startAt")));

        assertThat(bookingRepository.count()).isEqualTo(1);
        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-11-01")
                        .param("to", "2026-11-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots", hasSize(3)))
                .andExpect(jsonPath("$.slots[0].startAt").value("2026-11-01T05:00:00Z"))
                .andExpect(jsonPath("$.slots[0].available").value(true))
                .andExpect(jsonPath("$.slots[1].startAt").value("2026-11-01T05:30:00Z"))
                .andExpect(jsonPath("$.slots[1].available").value(false))
                .andExpect(jsonPath("$.slots[2].startAt").value("2026-11-01T07:00:00Z"))
                .andExpect(jsonPath("$.slots[2].available").value(true));
    }

    @Test
    void rescheduleRejectsNonexistentLocalTimeDuringSpringForward() throws Exception {
        clock.setInstant(SPRING_RESCHEDULE_CLOCK);
        UUID resourceId = createNewYorkSundayResource(
                "Cancha DST Reprogramación Primavera",
                LocalTime.of(1, 30),
                LocalTime.of(3, 30));
        Instant originalStart = Instant.parse("2026-03-01T06:30:00Z");
        Instant validDestination = Instant.parse("2026-03-08T06:30:00Z");
        Instant gapEquivalent = Instant.parse("2026-03-08T07:30:00Z");
        UUID bookingId = createPending(resourceId, originalStart, "reschedule-spring@example.com");
        confirm(bookingId, "reschedule-spring@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        reschedule(bookingId, gapEquivalent, "reschedule-spring@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("startAt")));

        Booking unchanged = reload(bookingId);
        assertThat(unchanged.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(unchanged.getStartAt()).isEqualTo(originalStart);
        assertThat(unchanged.getPreviousStartAt()).isNull();

        reschedule(bookingId, validDestination, "reschedule-spring@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.startAt").value("2026-03-08T06:30:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-03-08T07:00:00Z"))
                .andExpect(jsonPath("$.previousStartAt").value("2026-03-01T06:30:00Z"))
                .andExpect(jsonPath("$.previousEndAt").value("2026-03-01T07:00:00Z"))
                .andExpect(jsonPath("$.reprogrammedAt").value("2026-02-28T12:00:00Z"));
    }

    @Test
    void rescheduleAcceptsOnlyFirstRepeatedLocalOccurrenceDuringFallBack() throws Exception {
        clock.setInstant(FALL_RESCHEDULE_CLOCK);
        UUID resourceId = createNewYorkSundayResource(
                "Cancha DST Reprogramación Otoño",
                LocalTime.of(1, 0),
                LocalTime.of(2, 30));
        Instant originalStart = Instant.parse("2026-10-25T05:30:00Z");
        Instant validDestination = Instant.parse("2026-11-01T05:30:00Z");
        Instant secondOccurrence = Instant.parse("2026-11-01T06:30:00Z");
        UUID bookingId = createPending(resourceId, originalStart, "reschedule-fall@example.com");
        confirm(bookingId, "reschedule-fall@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        reschedule(bookingId, secondOccurrence, "reschedule-fall@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("startAt")));

        Booking unchanged = reload(bookingId);
        assertThat(unchanged.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(unchanged.getStartAt()).isEqualTo(originalStart);
        assertThat(unchanged.getPreviousStartAt()).isNull();

        reschedule(bookingId, validDestination, "reschedule-fall@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.startAt").value("2026-11-01T05:30:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-11-01T06:00:00Z"))
                .andExpect(jsonPath("$.previousStartAt").value("2026-10-25T05:30:00Z"))
                .andExpect(jsonPath("$.previousEndAt").value("2026-10-25T06:00:00Z"))
                .andExpect(jsonPath("$.reprogrammedAt").value("2026-10-24T12:00:00Z"));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-11-01")
                        .param("to", "2026-11-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots", hasSize(3)))
                .andExpect(jsonPath("$.slots[0].startAt").value("2026-11-01T05:00:00Z"))
                .andExpect(jsonPath("$.slots[0].available").value(true))
                .andExpect(jsonPath("$.slots[1].startAt").value("2026-11-01T05:30:00Z"))
                .andExpect(jsonPath("$.slots[1].available").value(false))
                .andExpect(jsonPath("$.slots[2].startAt").value("2026-11-01T07:00:00Z"))
                .andExpect(jsonPath("$.slots[2].available").value(true));
    }

    private UUID createNewYorkSundayResource(
            String name,
            LocalTime openingTime,
            LocalTime closingTime) {
        return resourceService.create(new CreateResourceRequest(
                        name,
                        ResourceType.COURT,
                        5,
                        "Sede",
                        "Recurso de prueba DST",
                        "America/New_York",
                        30,
                        0,
                        List.of(new ScheduleWindowRequest(
                                DayOfWeek.SUNDAY, openingTime, closingTime))))
                .id();
    }

    private Optional<Slot> matchSlot(UUID resourceId, Instant startAt) {
        return inReadOnlyTransaction(() -> {
            Resource resource = resourceRepository.findById(resourceId).orElseThrow();
            return BookingSlotMatcher.match(resource, startAt);
        });
    }

    private void assertAvailabilityMatchesGenerator(
            MvcResult result,
            UUID resourceId,
            LocalDate date,
            List<String> expectedStarts,
            List<String> expectedEnds) throws Exception {
        String body = result.getResponse().getContentAsString();
        List<String> starts = JsonPath.read(body, "$.slots[*].startAt");
        List<String> ends = JsonPath.read(body, "$.slots[*].endAt");
        List<Boolean> available = JsonPath.read(body, "$.slots[*].available");
        List<Slot> generated = inReadOnlyTransaction(() -> {
            Resource resource = resourceRepository.findById(resourceId).orElseThrow();
            return SlotGenerator.generate(
                    resource.isActive(),
                    resource.getSchedule(),
                    NEW_YORK,
                    Duration.ofMinutes(resource.getSlotDurationMinutes()),
                    Duration.ofMinutes(resource.getBufferMinutes()),
                    date);
        });

        assertThat(starts).containsExactlyElementsOf(
                generated.stream().map(slot -> slot.startAt().toString()).toList());
        assertThat(ends).containsExactlyElementsOf(
                generated.stream().map(slot -> slot.endAt().toString()).toList());
        assertThat(starts).containsExactlyElementsOf(expectedStarts);
        assertThat(ends).containsExactlyElementsOf(expectedEnds);
        assertThat(available).containsOnly(true);
    }

    private <T> T inReadOnlyTransaction(Supplier<T> action) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setReadOnly(true);
        return transactionTemplate.execute(status -> action.get());
    }

    private UUID createPending(UUID resourceId, Instant startAt, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(resourceId, startAt, "Cliente DST", email)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();
        return UUID.fromString(JsonPath.read(
                result.getResponse().getContentAsString(), "$.id"));
    }

    private ResultActions confirm(UUID bookingId, String email) throws Exception {
        return mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", bookingId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions reschedule(UUID bookingId, Instant startAt, String email)
            throws Exception {
        return mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", bookingId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"startAt\":\"" + startAt + "\",\"email\":\"" + email + "\"}"));
    }

    private Booking reload(UUID bookingId) {
        return bookingRepository.findById(bookingId).orElseThrow();
    }

    private static String bookingBody(UUID resourceId, Instant startAt, String clientName,
            String email) {
        return """
                {
                  "resourceId": "%s",
                  "startAt": "%s",
                  "clientName": "%s",
                  "email": "%s"
                }
                """.formatted(resourceId, startAt, clientName, email);
    }
}
