package com.reservations.api.booking.api;

import com.jayway.jsonpath.JsonPath;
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
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class BookingLifecycleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-21T08:00:00Z");
    private static final LocalDate MONDAY = LocalDate.parse("2026-12-21");
    private static final LocalDate TUESDAY = LocalDate.parse("2026-12-22");
    private static final LocalDate WEDNESDAY = LocalDate.parse("2026-12-23");
    private static final LocalDate THURSDAY = LocalDate.parse("2026-12-24");

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(NOW);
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
    void cleanDatabase() {
        clock.setInstant(NOW);
        new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
        resourceRepository.deleteAll();
    }

    @Test
    void availabilityMarksOccupiedSlotsExcludesPastAndNeverExposesOccupantData() throws Exception {
        UUID resourceId = createResource("Cancha Disponibilidad");
        createPending(resourceId, slot(MONDAY, 10), "ana@example.com");

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-12-20")
                        .param("to", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resourceId").value(resourceId.toString()))
                .andExpect(jsonPath("$.from").value("2026-12-20"))
                .andExpect(jsonPath("$.to").value("2026-12-22"))
                .andExpect(jsonPath("$.slots", hasSize(6)))
                .andExpect(jsonPath("$.slots[0].startAt").value("2026-12-21T09:00:00Z"))
                .andExpect(jsonPath("$.slots[0].endAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.slots[0].available").value(true))
                .andExpect(jsonPath("$.slots[1].startAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.slots[1].available").value(false))
                .andExpect(jsonPath("$.slots[2].startAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.slots[2].available").value(true))
                .andExpect(jsonPath("$.slots[3].startAt").value("2026-12-22T09:00:00Z"))
                .andExpect(jsonPath("$.slots[3].available").value(true))
                .andExpect(jsonPath("$.slots[0]", aMapWithSize(3)))
                .andExpect(jsonPath("$.slots[1]", aMapWithSize(3)))
                .andExpect(content().string(not(containsString("ana@example.com"))))
                .andExpect(content().string(not(containsString("Cliente Prueba"))))
                .andExpect(content().string(not(containsString("PENDING"))));
    }

    @Test
    void availabilityValidatesRangeHandlesClosedDaysAndRejectsInactiveResource() throws Exception {
        UUID mondayOnly = createResource(
                "Cancha Solo Lunes",
                "UTC",
                60,
                0,
                List.of(new ScheduleWindowRequest(
                        DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(12, 0))));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", mondayOnly)
                        .param("from", "2026-12-22")
                        .param("to", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots", hasSize(0)));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", mondayOnly)
                        .param("from", "2026-12-23")
                        .param("to", "2026-12-22"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("from", "to")));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", mondayOnly)
                        .param("from", "2026-12-21")
                        .param("to", "2027-01-21"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", mondayOnly)
                        .param("from", "2026-12-21")
                        .param("to", "2027-01-20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots", hasSize(15)));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", mondayOnly)
                        .param("from", "no-es-fecha")
                        .param("to", "2026-12-22"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));

        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", mondayOnly))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", mondayOnly)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void createBookingValidatesPayloadSlotEligibilityAndReturnsConflictWithSuggestion() throws Exception {
        UUID resourceId = createResource("Cancha Creación");
        Instant startAt = slot(MONDAY, 10);

        MvcResult createResult = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, startAt, "Ana Pérez", "Ana@Example.com",
                                "+5491112345678", "Primera visita")))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$", aMapWithSize(16)))
                .andExpect(jsonPath("$.startAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.clientName").value("Ana Pérez"))
                .andExpect(jsonPath("$.email").value("Ana@Example.com"))
                .andExpect(jsonPath("$.phone").value("+5491112345678"))
                .andExpect(jsonPath("$.note").value("Primera visita"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:05:00Z"))
                .andExpect(jsonPath("$.expiredAt").value(nullValue()))
                .andExpect(jsonPath("$.createdAt").value("2026-12-21T08:00:00Z"))
                .andExpect(jsonPath("$.confirmedAt").value(nullValue()))
                .andExpect(jsonPath("$.cancelledAt").value(nullValue()))
                .andExpect(jsonPath("$.reprogrammedAt").value(nullValue()))
                .andExpect(jsonPath("$.previousStartAt").value(nullValue()))
                .andExpect(jsonPath("$.previousEndAt").value(nullValue()))
                .andExpect(jsonPath("$.updatedAt").doesNotExist())
                .andExpect(jsonPath("$.resourceId").doesNotExist())
                .andReturn();
        String createdId = JsonPath.read(
                createResult.getResponse().getContentAsString(), "$.id");
        assertThat(createResult.getResponse().getHeader("Location"))
                .endsWith("/api/v1/bookings/" + createdId);

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(resourceId, startAt, "Luis", "luis@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"))
                .andExpect(jsonPath("$.message").value("El turno solicitado ya no está disponible."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot", aMapWithSize(2)))
                .andExpect(jsonPath("$.suggestedSlot.startAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.suggestedSlot.endAt").value("2026-12-21T12:00:00Z"))
                .andExpect(content().string(not(containsString("ana@example.com"))))
                .andExpect(content().string(not(containsString("Ana@Example.com"))))
                .andExpect(content().string(not(containsString("Ana Pérez"))))
                .andExpect(content().string(not(containsString(createdId))));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(resourceId, slot(MONDAY, 11), "   ", "no-es-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("clientName", "email")));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, startAt.plus(Duration.ofMinutes(15)),
                                "Luis", "luis@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("startAt")));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId,
                                slot(MONDAY.plusDays(31), 10),
                                "Futuro Lejano",
                                "lejano@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId,
                                slot(MONDAY.plusDays(30), 10),
                                "Futuro Límite",
                                "limite@example.com")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                UUID.randomUUID(), slot(MONDAY, 11), "Luis", "luis@example.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        UUID inactiveResource = createResource("Cancha Inactiva");
        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", inactiveResource))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(inactiveResource, startAt, "Luis", "luis2@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        clock.setInstant(startAt);
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(resourceId, startAt, "Pasado", "pasado@example.com")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"));
    }

    @Test
    void confirmBeforeExpiryIsIdempotentAndPreservesBookingData() throws Exception {
        UUID resourceId = createResource("Cancha Confirmación");
        UUID bookingId = createPending(resourceId, slot(MONDAY, 10), "Ana@Example.com");

        clock.advance(Duration.ofMinutes(2));
        confirm(bookingId, " ana@example.com ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.startAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.clientName").value("Cliente Prueba"))
                .andExpect(jsonPath("$.email").value("Ana@Example.com"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:05:00Z"))
                .andExpect(jsonPath("$.confirmedAt").value("2026-12-21T08:02:00Z"));

        clock.advance(Duration.ofMinutes(1));
        confirm(bookingId, "ANA@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedAt").value("2026-12-21T08:02:00Z"));

        confirm(bookingId, "otro@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("email")));

        Booking persisted = reload(bookingId);
        assertThat(persisted.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(persisted.getConfirmedAt()).isEqualTo(Instant.parse("2026-12-21T08:02:00Z"));
        assertThat(persisted.getStartAt()).isEqualTo(slot(MONDAY, 10));
        assertThat(persisted.getEmail()).isEqualTo("Ana@Example.com");
    }

    @Test
    void confirmAtOrAfterExpiryAndForStartedSlotReturnsConflictAndPersistsExpired()
            throws Exception {
        UUID exactResource = createResource("Cancha Exacta");
        UUID exactBooking = createPending(exactResource, slot(TUESDAY, 10), "exact@example.com");

        UUID afterResource = createResource("Cancha Después");
        UUID afterBooking = createPending(afterResource, slot(WEDNESDAY, 10), "after@example.com");

        clock.advance(Duration.ofMinutes(5));

        confirm(exactBooking, "exact@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));
        Booking exact = reload(exactBooking);
        assertThat(exact.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(exact.getExpiredAt()).isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));

        clock.advance(Duration.ofSeconds(1));
        confirm(afterBooking, "after@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));
        Booking after = reload(afterBooking);
        assertThat(after.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(after.getExpiredAt()).isEqualTo(Instant.parse("2026-12-21T08:05:01Z"));

        confirm(exactBooking, "exact@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));

        UUID startedResource = createResource("Cancha Iniciada");
        clock.setInstant(Instant.parse("2026-12-21T09:59:30Z"));
        MvcResult createStarted = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                startedResource, slot(MONDAY, 10), "Iniciada", "iniciada@example.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.expiresAt").value("2026-12-21T10:00:00Z"))
                .andReturn();
        UUID startedBooking = UUID.fromString(JsonPath.read(
                createStarted.getResponse().getContentAsString(), "$.id"));

        clock.setInstant(slot(MONDAY, 10));
        confirm(startedBooking, "iniciada@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));
        Booking started = reload(startedBooking);
        assertThat(started.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(started.getExpiredAt()).isEqualTo(slot(MONDAY, 10));
    }

    @Test
    void lazyExpirationReleasesSlotOnAvailabilityAndList() throws Exception {
        UUID resourceId = createResource("Cancha Expiración");
        UUID pendingMonday = createPending(resourceId, slot(MONDAY, 10), "ana@example.com");

        clock.advance(Duration.ofMinutes(5));
        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[1].startAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.slots[1].available").value(true));

        Booking expired = reload(pendingMonday);
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));

        UUID pendingTuesday = createPending(resourceId, slot(TUESDAY, 10), "luis@example.com");
        clock.advance(Duration.ofMinutes(5));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", resourceId)
                        .param("from", "2026-12-22")
                        .param("to", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(pendingTuesday.toString()))
                .andExpect(jsonPath("$[0].status").value("EXPIRED"))
                .andExpect(jsonPath("$[0].expiredAt").value("2026-12-21T08:10:00Z"));
    }

    @Test
    void lazyExpirationReleasesPendingEmailLimitAcrossResources() throws Exception {
        UUID firstResource = createResource("Cancha Uno");
        UUID secondResource = createResource("Cancha Dos");
        UUID expiredOnFirst = createPending(firstResource, slot(MONDAY, 10), "Ana@Example.com");

        clock.advance(Duration.ofMinutes(5));
        UUID createdOnSecond = createPending(secondResource, slot(TUESDAY, 10), " ana@example.com ");

        Booking previouslyPending = reload(expiredOnFirst);
        assertThat(previouslyPending.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(previouslyPending.getExpiredAt()).isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));

        Booking replacement = reload(createdOnSecond);
        assertThat(replacement.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(replacement.getEmail()).isEqualTo("ana@example.com");
        assertThat(replacement.getExpiresAt()).isEqualTo(Instant.parse("2026-12-21T08:10:00Z"));
    }

    @Test
    void lazyExpirationAppliesOnCancelAndReschedule() throws Exception {
        UUID cancelResource = createResource("Cancha Cancelación Vencida");
        UUID dueForCancel = createPending(cancelResource, slot(MONDAY, 10), "cancel@example.com");

        UUID rescheduleResource = createResource("Cancha Reprogramación Vencida");
        UUID confirmed = createPending(rescheduleResource, slot(MONDAY, 9), "confirmed@example.com");
        confirm(confirmed, "confirmed@example.com").andExpect(status().isOk());
        UUID dueOnReschedule = createPending(
                rescheduleResource, slot(MONDAY, 10), "pending@example.com");

        clock.advance(Duration.ofMinutes(5));

        cancel(dueForCancel, "cancel@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));
        Booking canceledAfterExpiry = reload(dueForCancel);
        assertThat(canceledAfterExpiry.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(canceledAfterExpiry.getExpiredAt())
                .isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));

        reschedule(confirmed, slot(TUESDAY, 9), "confirmed@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.startAt").value("2026-12-22T09:00:00Z"));
        Booking expiredByReschedule = reload(dueOnReschedule);
        assertThat(expiredByReschedule.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expiredByReschedule.getExpiredAt())
                .isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));
    }

    @Test
    void pendingLimitPerEmailIsEnforcedAndReleasedOnConfirmCancelAndExpiry() throws Exception {
        UUID resourceId = createResource("Cancha Límite");
        UUID first = createPending(resourceId, slot(MONDAY, 10), "Ana@Example.com");

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, slot(MONDAY, 10), "Ana", " ana@example.com ")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, slot(TUESDAY, 10), "Ana", "ANA@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PENDING_BOOKING_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        confirm(first, "ana@example.com").andExpect(status().isOk());
        UUID second = createPending(resourceId, slot(TUESDAY, 10), "ana@example.com");
        cancel(second, "ana@example.com").andExpect(status().isOk());
        UUID third = createPending(resourceId, slot(WEDNESDAY, 10), "ana@example.com");

        clock.advance(Duration.ofMinutes(5));
        UUID fourth = createPending(resourceId, slot(THURSDAY, 10), "ana@example.com");

        assertThat(reload(third).getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(reload(fourth).getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(bookingRepository.count()).isEqualTo(4);
        assertThat(bookingRepository.findById(first).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.CONFIRMED);
        assertThat(bookingRepository.findById(second).orElseThrow().getStatus())
                .isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void cancelPendingAndConfirmedIsIdempotentAndRejectsExpiredOrStartedBooking()
            throws Exception {
        UUID resourceId = createResource("Cancha Cancelación");
        UUID pending = createPending(resourceId, slot(MONDAY, 10), "c@example.com");

        cancel(pending, "c@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledAt").value("2026-12-21T08:00:00Z"))
                .andExpect(jsonPath("$.clientName").value("Cliente Prueba"));
        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[1].startAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.slots[1].available").value(true));

        cancel(pending, "c@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledAt").value("2026-12-21T08:00:00Z"));
        confirm(pending, "c@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));

        UUID confirmed = createPending(resourceId, slot(MONDAY, 9), "d@example.com");
        confirm(confirmed, "d@example.com").andExpect(status().isOk());
        cancel(confirmed, "otro@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("email")));
        assertThat(reload(confirmed).getStatus()).isEqualTo(BookingStatus.CONFIRMED);

        cancel(confirmed, "d@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        cancel(confirmed, "d@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        UUID expiring = createPending(resourceId, slot(TUESDAY, 11), "e@example.com");
        clock.advance(Duration.ofMinutes(5));
        cancel(expiring, "e@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));
        Booking expired = reload(expiring);
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));
        cancel(expiring, "e@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));

        clock.setInstant(Instant.parse("2026-12-21T08:05:00Z"));
        UUID willStartConfirmed = createPending(resourceId, slot(MONDAY, 11), "f@example.com");
        confirm(willStartConfirmed, "f@example.com").andExpect(status().isOk());

        clock.setInstant(Instant.parse("2026-12-22T09:59:30Z"));
        UUID willStartPending = createPending(resourceId, slot(TUESDAY, 10), "g@example.com");

        clock.setInstant(Instant.parse("2026-12-22T10:00:00Z"));
        cancel(willStartConfirmed, "f@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_ALREADY_STARTED"));
        assertThat(reload(willStartConfirmed).getStatus()).isEqualTo(BookingStatus.CONFIRMED);

        cancel(willStartPending, "g@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));
        Booking expiredStarted = reload(willStartPending);
        assertThat(expiredStarted.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expiredStarted.getExpiredAt()).isEqualTo(Instant.parse("2026-12-22T10:00:00Z"));
    }

    @Test
    void cancelIsAllowedEvenWhenResourceIsInactive() throws Exception {
        UUID resourceId = createResource("Cancha Inactiva Cancelación");
        UUID confirmed = createPending(resourceId, slot(MONDAY, 10), "p@example.com");
        confirm(confirmed, "p@example.com").andExpect(status().isOk());
        UUID pending = createPending(resourceId, slot(MONDAY, 11), "q@example.com");

        deactivateDirectly(resourceId);

        cancel(confirmed, "p@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        cancel(pending, "q@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        Resource reloaded = resourceRepository.findById(resourceId).orElseThrow();
        assertThat(reloaded.isActive()).isFalse();
        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"));
    }

    @Test
    void rescheduleMovesConfirmedBookingAndKeepsOriginalIntactOnConflict() throws Exception {
        UUID resourceId = createResource("Cancha Reprogramación");
        UUID booking = createPending(resourceId, slot(MONDAY, 10), "a@example.com");
        confirm(booking, "a@example.com").andExpect(status().isOk());

        clock.setInstant(Instant.parse("2026-12-21T08:01:00Z"));
        reschedule(booking, slot(MONDAY, 11), "a@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(booking.toString()))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.startAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$.previousStartAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.previousEndAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.reprogrammedAt").value("2026-12-21T08:01:00Z"))
                .andExpect(jsonPath("$.confirmedAt").value("2026-12-21T08:00:00Z"))
                .andExpect(jsonPath("$.clientName").value("Cliente Prueba"))
                .andExpect(jsonPath("$.email").value("a@example.com"));

        clock.setInstant(Instant.parse("2026-12-21T08:02:00Z"));
        reschedule(booking, slot(MONDAY, 11), "a@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.previousStartAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.reprogrammedAt").value("2026-12-21T08:01:00Z"));

        UUID occupant = createPending(resourceId, slot(MONDAY, 9), "b@example.com");
        confirm(occupant, "b@example.com").andExpect(status().isOk());
        clock.setInstant(Instant.parse("2026-12-21T08:03:00Z"));

        reschedule(booking, slot(MONDAY, 9), "a@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"))
                .andExpect(jsonPath("$.suggestedSlot", aMapWithSize(2)))
                .andExpect(jsonPath("$.suggestedSlot.startAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.suggestedSlot.endAt").value("2026-12-21T11:00:00Z"))
                .andExpect(content().string(not(containsString("b@example.com"))))
                .andExpect(content().string(not(containsString(occupant.toString()))));

        Booking original = reload(booking);
        assertThat(original.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(original.getStartAt()).isEqualTo(slot(MONDAY, 11));
        assertThat(original.getEndAt()).isEqualTo(slot(MONDAY, 11).plus(Duration.ofHours(1)));
        assertThat(original.getPreviousStartAt()).isEqualTo(slot(MONDAY, 10));
        assertThat(original.getReprogrammedAt())
                .isEqualTo(Instant.parse("2026-12-21T08:01:00Z"));
        assertThat(reload(occupant).getStartAt()).isEqualTo(slot(MONDAY, 9));
        assertThat(reload(occupant).getStatus()).isEqualTo(BookingStatus.CONFIRMED);

        mockMvc.perform(get("/api/v1/resources/{resourceId}/availability", resourceId)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[0].available").value(false))
                .andExpect(jsonPath("$.slots[1].available").value(true))
                .andExpect(jsonPath("$.slots[2].available").value(false));
    }

    @Test
    void rescheduleRejectsInvalidStateDestinationAndStartedBooking() throws Exception {
        UUID resourceId = createResource("Cancha Errores Reprogramación");

        UUID pending = createPending(resourceId, slot(MONDAY, 10), "p@example.com");
        reschedule(pending, slot(MONDAY, 11), "p@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));
        assertThat(reload(pending).getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(reload(pending).getStartAt()).isEqualTo(slot(MONDAY, 10));

        UUID confirmed = createPending(resourceId, slot(MONDAY, 11), "c@example.com");
        confirm(confirmed, "c@example.com").andExpect(status().isOk());

        reschedule(confirmed, slot(TUESDAY, 10), "otro@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("email")));

        reschedule(confirmed, slot(MONDAY, 11).plus(Duration.ofMinutes(15)), "c@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("startAt")));

        // 10:30 is a valid slot in a 30-minute resource but not in this 60-minute resource.
        reschedule(confirmed, slot(TUESDAY, 10).plus(Duration.ofMinutes(30)), "c@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"));

        reschedule(confirmed, slot(MONDAY.plusDays(31), 10), "c@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"));

        Booking stillConfirmed = reload(confirmed);
        assertThat(stillConfirmed.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(stillConfirmed.getStartAt()).isEqualTo(slot(MONDAY, 11));

        UUID inactiveResource = createResource("Cancha Inactiva Reprogramación");
        UUID onInactive = createPending(inactiveResource, slot(MONDAY, 10), "i@example.com");
        confirm(onInactive, "i@example.com").andExpect(status().isOk());
        deactivateDirectly(inactiveResource);
        reschedule(onInactive, slot(MONDAY, 11), "i@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"));
        assertThat(reload(onInactive).getStartAt()).isEqualTo(slot(MONDAY, 10));

        UUID futureResource = createResource("Cancha Futura Reprogramación");
        UUID futureBooking = createPending(futureResource, slot(TUESDAY, 10), "f@example.com");
        confirm(futureBooking, "f@example.com").andExpect(status().isOk());

        clock.setInstant(slot(TUESDAY, 9));
        reschedule(futureBooking, slot(TUESDAY, 9), "f@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SLOT"));

        clock.setInstant(slot(TUESDAY, 10));
        reschedule(futureBooking, slot(TUESDAY, 11), "f@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_ALREADY_STARTED"));
        Booking started = reload(futureBooking);
        assertThat(started.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(started.getStartAt()).isEqualTo(slot(TUESDAY, 10));
    }

    @Test
    void listReturnsAllStatusesInStableOrderAndAllowsInactiveResource() throws Exception {
        UUID resourceId = createResource("Cancha Listado");

        UUID cancelled = createPending(resourceId, slot(MONDAY, 9), "cancel@example.com");
        cancel(cancelled, "cancel@example.com").andExpect(status().isOk());
        UUID confirmed = createPending(resourceId, slot(MONDAY, 10), "confirm@example.com");
        confirm(confirmed, "confirm@example.com").andExpect(status().isOk());
        UUID expired = createPending(resourceId, slot(MONDAY, 11), "expire@example.com");

        clock.setInstant(Instant.parse("2026-12-21T08:05:00Z"));
        UUID dueForList = createPending(resourceId, slot(TUESDAY, 10), "list@example.com");

        clock.setInstant(Instant.parse("2026-12-21T08:09:00Z"));
        UUID activePending = createPending(resourceId, slot(TUESDAY, 11), "active@example.com");
        UUID outsideRange = createPending(resourceId, slot(WEDNESDAY, 9), "outside@example.com");

        clock.setInstant(Instant.parse("2026-12-21T08:10:00Z"));
        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", resourceId)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].id").value(cancelled.toString()))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$[0]", aMapWithSize(16)))
                .andExpect(jsonPath("$[0].clientName").value("Cliente Prueba"))
                .andExpect(jsonPath("$[0].updatedAt").doesNotExist())
                .andExpect(jsonPath("$[0].resourceId").doesNotExist())
                .andExpect(jsonPath("$[1].id").value(confirmed.toString()))
                .andExpect(jsonPath("$[1].status").value("CONFIRMED"))
                .andExpect(jsonPath("$[2].id").value(expired.toString()))
                .andExpect(jsonPath("$[2].status").value("EXPIRED"))
                .andExpect(jsonPath("$[2].expiredAt").value("2026-12-21T08:05:00Z"))
                .andExpect(jsonPath("$[3].id").value(dueForList.toString()))
                .andExpect(jsonPath("$[3].status").value("EXPIRED"))
                .andExpect(jsonPath("$[3].expiredAt").value("2026-12-21T08:10:00Z"))
                .andExpect(jsonPath("$[4].id").value(activePending.toString()))
                .andExpect(jsonPath("$[4].status").value("PENDING"))
                .andExpect(content().string(not(containsString(outsideRange.toString()))));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", resourceId)
                        .param("from", "2026-12-28")
                        .param("to", "2026-12-28"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", resourceId)
                        .param("from", "2026-12-22")
                        .param("to", "2026-12-21"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("from", "to")));

        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", UUID.randomUUID())
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-22"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        UUID inactiveResource = createResource("Cancha Listado Inactiva");
        UUID inactiveBooking = createPending(inactiveResource, slot(MONDAY, 9), "hist@example.com");
        clock.setInstant(slot(MONDAY, 9));
        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", inactiveResource))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        assertThat(reload(inactiveBooking).getStatus()).isEqualTo(BookingStatus.EXPIRED);

        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", inactiveResource)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(inactiveBooking.toString()))
                .andExpect(jsonPath("$[0].status").value("EXPIRED"));
    }

    @Test
    void pendingExpirationIsFixedAtCreationAndCappedAtSlotStart() throws Exception {
        UUID resourceId = createResource("Cancha Expiración Acotada");

        MvcResult created = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, slot(MONDAY, 11), "Fijo", "fijo@example.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:05:00Z"))
                .andReturn();
        UUID fixedBooking = UUID.fromString(JsonPath.read(
                created.getResponse().getContentAsString(), "$.id"));

        clock.setInstant(Instant.parse("2026-12-21T08:02:00Z"));
        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", resourceId)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T08:05:00Z"));

        clock.setInstant(Instant.parse("2026-12-21T08:05:00Z"));
        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", resourceId)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(fixedBooking.toString()))
                .andExpect(jsonPath("$[0].status").value("EXPIRED"))
                .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T08:05:00Z"))
                .andExpect(jsonPath("$[0].expiredAt").value("2026-12-21T08:05:00Z"));

        clock.setInstant(Instant.parse("2026-12-21T09:57:30Z"));
        MvcResult capped = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, slot(MONDAY, 10), "Tope", "tope@example.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.expiresAt").value("2026-12-21T10:00:00Z"))
                .andReturn();
        UUID cappedBooking = UUID.fromString(JsonPath.read(
                capped.getResponse().getContentAsString(), "$.id"));

        clock.setInstant(Instant.parse("2026-12-21T09:59:59Z"));
        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", resourceId)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(cappedBooking.toString()))
                .andExpect(jsonPath("$[0].status").value("PENDING"))
                .andExpect(jsonPath("$[0].expiresAt").value("2026-12-21T10:00:00Z"));

        clock.setInstant(slot(MONDAY, 10));
        confirm(cappedBooking, "tope@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));
        cancel(cappedBooking, "tope@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BOOKING_EXPIRED"));
        Booking expired = reload(cappedBooking);
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(slot(MONDAY, 10));
        assertThat(expired.getExpiresAt()).isEqualTo(slot(MONDAY, 10));
    }

    @Test
    void deactivationAllowsExpiredPendingAndRejectsActivePendingAndConfirmedFuture()
            throws Exception {
        UUID expiredResource = createResource("Cancha Desactivar Vencido");
        UUID expiredBooking = createPending(expiredResource, slot(MONDAY, 10), "exp@example.com");
        clock.advance(Duration.ofMinutes(5));

        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", expiredResource))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        Booking expired = reload(expiredBooking);
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));

        UUID pendingResource = createResource("Cancha Desactivar Vigente");
        UUID pendingBooking = createPending(pendingResource, slot(MONDAY, 10), "vig@example.com");
        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", pendingResource))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("RESOURCE_HAS_FUTURE_BOOKINGS"));
        assertThat(resourceRepository.findById(pendingResource).orElseThrow().isActive()).isTrue();
        assertThat(reload(pendingBooking).getStatus()).isEqualTo(BookingStatus.PENDING);

        UUID confirmedResource = createResource("Cancha Desactivar Confirmada");
        UUID confirmedBooking = createPending(
                confirmedResource, slot(MONDAY, 10), "conf@example.com");
        confirm(confirmedBooking, "conf@example.com").andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", confirmedResource))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_HAS_FUTURE_BOOKINGS"));
        assertThat(resourceRepository.findById(confirmedResource).orElseThrow().isActive()).isTrue();
        assertThat(reload(confirmedBooking).getStatus()).isEqualTo(BookingStatus.CONFIRMED);

        clock.setInstant(Instant.parse("2026-12-21T08:10:00Z"));
        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", pendingResource))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
        Booking expiredOnDeactivate = reload(pendingBooking);
        assertThat(expiredOnDeactivate.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expiredOnDeactivate.getExpiredAt())
                .isEqualTo(Instant.parse("2026-12-21T08:10:00Z"));
    }

    @Test
    void errorsUseUniformFormatWithFieldsSuggestionAndNoOccupantIdentity() throws Exception {
        UUID resourceId = createResource("Cancha Errores");
        UUID occupantId = createPending(resourceId, slot(MONDAY, 10), "occupant@example.com");
        confirm(occupantId, "occupant@example.com").andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                UUID.randomUUID(), slot(MONDAY, 11), "X", "x@example.com")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/v1/bookings"))
                .andExpect(jsonPath("$.timestamp").value(endsWith("Z")));

        UUID missingBooking = UUID.randomUUID();
        confirm(missingBooking, "x@example.com")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/v1/bookings/" + missingBooking + "/confirm")
                );

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "resourceId": "%s",
                                  "startAt": "no-es-un-instant",
                                  "clientName": "X",
                                  "email": "x@example.com"
                                }
                                """.formatted(resourceId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("startAt")));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(resourceId, slot(MONDAY, 10), "X", "x@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"))
                .andExpect(jsonPath("$.message").value("El turno solicitado ya no está disponible."))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot", aMapWithSize(2)))
                .andExpect(jsonPath("$.suggestedSlot.startAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.suggestedSlot.endAt").value("2026-12-21T12:00:00Z"))
                .andExpect(content().string(not(containsString("occupant@example.com"))))
                .andExpect(content().string(not(containsString(occupantId.toString()))))
                .andExpect(content().string(not(containsString("Cliente Prueba"))));

        UUID inactiveResource = createResource("Cancha Errores Inactiva");
        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", inactiveResource))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                inactiveResource, slot(MONDAY, 11), "X", "x2@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());

        confirm(occupantId, "wrong@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"))
                .andExpect(jsonPath("$.path")
                        .value("/api/v1/bookings/" + occupantId + "/confirm"))
                .andExpect(jsonPath("$.errors[*].field", hasItems("email")));
    }

    private UUID createResource(String name) {
        return createResource(name, "UTC", 60, 0, allDaysSchedule());
    }

    private UUID createResource(
            String name,
            String timezone,
            int slotDurationMinutes,
            int bufferMinutes,
            List<ScheduleWindowRequest> schedule) {
        return resourceService.create(new CreateResourceRequest(
                        name,
                        ResourceType.COURT,
                        5,
                        "Sede",
                        "Recurso de prueba",
                        timezone,
                        slotDurationMinutes,
                        bufferMinutes,
                        schedule))
                .id();
    }

    private static List<ScheduleWindowRequest> allDaysSchedule() {
        return Arrays.stream(DayOfWeek.values())
                .map(day -> new ScheduleWindowRequest(
                        day, LocalTime.of(9, 0), LocalTime.of(12, 0)))
                .toList();
    }

    private static Instant slot(LocalDate date, int hour) {
        return date.atTime(hour, 0).toInstant(ZoneOffset.UTC);
    }

    private static String bookingBody(
            UUID resourceId,
            Instant startAt,
            String clientName,
            String email) {
        return bookingBody(resourceId, startAt, clientName, email, null, null);
    }

    private static String bookingBody(
            UUID resourceId,
            Instant startAt,
            String clientName,
            String email,
            String phone,
            String note) {
        return """
                {
                  "resourceId": "%s",
                  "startAt": "%s",
                  "clientName": "%s",
                  "email": "%s",
                  "phone": %s,
                  "note": %s
                }
                """.formatted(resourceId, startAt, clientName, email,
                jsonNullable(phone), jsonNullable(note));
    }

    private static String jsonNullable(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private static String emailBody(String email) {
        return "{\"email\":\"" + email + "\"}";
    }

    private static String rescheduleBody(Instant startAt, String email) {
        return "{\"startAt\":\"" + startAt + "\",\"email\":\"" + email + "\"}";
    }

    private UUID createPending(UUID resourceId, Instant startAt, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(resourceId, startAt, "Cliente Prueba", email)))
                .andExpect(status().isCreated())
                .andReturn();
        return UUID.fromString(JsonPath.read(
                result.getResponse().getContentAsString(), "$.id"));
    }

    private ResultActions confirm(UUID bookingId, String email) throws Exception {
        return mockMvc.perform(post("/api/v1/bookings/{bookingId}/confirm", bookingId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(emailBody(email)));
    }

    private ResultActions cancel(UUID bookingId, String email) throws Exception {
        return mockMvc.perform(post("/api/v1/bookings/{bookingId}/cancel", bookingId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(emailBody(email)));
    }

    private ResultActions reschedule(UUID bookingId, Instant startAt, String email) throws Exception {
        return mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", bookingId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rescheduleBody(startAt, email)));
    }

    private Booking reload(UUID bookingId) {
        return bookingRepository.findById(bookingId).orElseThrow();
    }

    private void deactivateDirectly(UUID resourceId) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.executeWithoutResult(status -> {
            Resource resource = resourceRepository.findById(resourceId).orElseThrow();
            resource.deactivate(clock.instant());
        });
    }
}
