package com.reservations.api.booking.api;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.jayway.jsonpath.JsonPath;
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
import com.reservations.api.booking.service.BookingHistoryRecorder;
import com.reservations.api.booking.service.BookingService;
import com.reservations.api.booking.service.PendingBookingExpirationService;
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
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.slf4j.event.KeyValuePair;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(BookingHistoryIntegrationTest.ClockConfiguration.class)
class BookingHistoryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-21T08:00:00Z");
    private static final LocalDate MONDAY = LocalDate.parse("2026-12-21");
    private static final LocalDate TUESDAY = LocalDate.parse("2026-12-22");

    private static final String CLIENT_NAME = "Ana Pérez";
    private static final String EMAIL = "Ana@Example.com";
    private static final String EMAIL_NORMALIZED = "ana@example.com";
    private static final String PHONE = "+5491112345678";
    private static final String NOTE = "Primera visita";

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
    private BookingService bookingService;

    @Autowired
    private PendingBookingExpirationService pendingBookingExpirationService;

    @Autowired
    private ResourceRepository resourceRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private BookingEventRepository bookingEventRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private BookingNotificationPort notificationPort;

    @BeforeEach
    void cleanDatabase() {
        clock.setInstant(NOW);
        reset(notificationPort);
        new TestDatabaseCleaner(jdbcTemplate).deleteBookingsAndEvents();
        resourceRepository.deleteAll();
    }

    @Test
    void fullHttpLifecycleRecordsChronologicalHistoryWithStateChainAndRescheduledSlots()
            throws Exception {
        UUID resourceId = createResource("Cancha Ciclo Completo");
        UUID bookingId = createPending(resourceId, slot(MONDAY, 10));

        clock.advance(Duration.ofMinutes(1));
        confirm(bookingId, " ana@example.com ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        clock.advance(Duration.ofMinutes(1));
        reschedule(bookingId, slot(MONDAY, 11), EMAIL_NORMALIZED)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.startAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$.previousStartAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.previousEndAt").value("2026-12-21T11:00:00Z"));

        clock.advance(Duration.ofMinutes(1));
        cancel(bookingId, EMAIL_NORMALIZED)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelledAt").value("2026-12-21T08:03:00Z"));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[0]", aMapWithSize(8)))
                .andExpect(jsonPath("$[0].eventType").value("CREATED"))
                .andExpect(jsonPath("$[0].occurredAt").value("2026-12-21T08:00:00Z"))
                .andExpect(jsonPath("$[0].fromStatus").value(nullValue()))
                .andExpect(jsonPath("$[0].toStatus").value("PENDING"))
                .andExpect(jsonPath("$[0].startAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$[0].endAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$[0].previousStartAt").value(nullValue()))
                .andExpect(jsonPath("$[0].previousEndAt").value(nullValue()))
                .andExpect(jsonPath("$[1]", aMapWithSize(8)))
                .andExpect(jsonPath("$[1].eventType").value("CONFIRMED"))
                .andExpect(jsonPath("$[1].occurredAt").value("2026-12-21T08:01:00Z"))
                .andExpect(jsonPath("$[1].fromStatus").value("PENDING"))
                .andExpect(jsonPath("$[1].toStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$[1].startAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$[1].endAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$[1].previousStartAt").value(nullValue()))
                .andExpect(jsonPath("$[1].previousEndAt").value(nullValue()))
                .andExpect(jsonPath("$[2]", aMapWithSize(8)))
                .andExpect(jsonPath("$[2].eventType").value("RESCHEDULED"))
                .andExpect(jsonPath("$[2].occurredAt").value("2026-12-21T08:02:00Z"))
                .andExpect(jsonPath("$[2].fromStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$[2].toStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$[2].startAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$[2].endAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$[2].previousStartAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$[2].previousEndAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$[3]", aMapWithSize(8)))
                .andExpect(jsonPath("$[3].eventType").value("CANCELLED"))
                .andExpect(jsonPath("$[3].occurredAt").value("2026-12-21T08:03:00Z"))
                .andExpect(jsonPath("$[3].fromStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$[3].toStatus").value("CANCELLED"))
                .andExpect(jsonPath("$[3].startAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$[3].endAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$[3].previousStartAt").value(nullValue()))
                .andExpect(jsonPath("$[3].previousEndAt").value(nullValue()))
                .andExpect(content().string(not(containsString(CLIENT_NAME))))
                .andExpect(content().string(not(containsString(EMAIL))))
                .andExpect(content().string(not(containsString(EMAIL_NORMALIZED))))
                .andExpect(content().string(not(containsString(PHONE))))
                .andExpect(content().string(not(containsString(NOTE))))
                .andExpect(content().string(not(containsString("clientName"))))
                .andExpect(content().string(not(containsString("bookingId"))))
                .andExpect(content().string(not(containsString("resourceId"))));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}", bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(16)))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.clientName").value(CLIENT_NAME))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.phone").value(PHONE))
                .andExpect(jsonPath("$.note").value(NOTE))
                .andExpect(jsonPath("$.createdAt").value("2026-12-21T08:00:00Z"))
                .andExpect(jsonPath("$.confirmedAt").value("2026-12-21T08:01:00Z"))
                .andExpect(jsonPath("$.reprogrammedAt").value("2026-12-21T08:02:00Z"))
                .andExpect(jsonPath("$.cancelledAt").value("2026-12-21T08:03:00Z"))
                .andExpect(jsonPath("$.startAt").value("2026-12-21T11:00:00Z"))
                .andExpect(jsonPath("$.endAt").value("2026-12-21T12:00:00Z"))
                .andExpect(jsonPath("$.previousStartAt").value("2026-12-21T10:00:00Z"))
                .andExpect(jsonPath("$.previousEndAt").value("2026-12-21T11:00:00Z"));

        Booking persisted = reload(bookingId);
        assertThat(persisted.getStatus()).isEqualTo(BookingStatus.CANCELLED);
        List<BookingEvent> events = eventsFor(bookingId);
        assertThat(events)
                .extracting(BookingEvent::getEventType)
                .containsExactly(
                        BookingEventType.CREATED,
                        BookingEventType.CONFIRMED,
                        BookingEventType.RESCHEDULED,
                        BookingEventType.CANCELLED);
        assertThat(events.get(0).getFromStatus()).isNull();
        assertThat(events.get(0).getToStatus()).isEqualTo(BookingStatus.PENDING);
        for (int i = 1; i < events.size(); i++) {
            assertThat(events.get(i).getFromStatus())
                    .isEqualTo(events.get(i - 1).getToStatus());
        }
        assertThat(events.get(events.size() - 1).getToStatus())
                .isEqualTo(persisted.getStatus());
        assertThat(events.get(2).getPreviousStartAt()).isEqualTo(slot(MONDAY, 10));
        assertThat(events.get(2).getPreviousEndAt()).isEqualTo(slot(MONDAY, 11));
        assertThat(events.get(2).getStartAt()).isEqualTo(slot(MONDAY, 11));
        assertThat(events.get(2).getEndAt()).isEqualTo(slot(MONDAY, 12));
    }

    @Test
    void historyKeepsStableOrderWhenEventsShareTheSameUtcInstant() throws Exception {
        UUID resourceId = createResource("Cancha Orden UTC");
        UUID bookingId = createPending(resourceId, slot(MONDAY, 10));

        confirm(bookingId, EMAIL_NORMALIZED)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confirmedAt").value("2026-12-21T08:00:00Z"));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].eventType").value("CREATED"))
                .andExpect(jsonPath("$[0].occurredAt").value("2026-12-21T08:00:00Z"))
                .andExpect(jsonPath("$[1].eventType").value("CONFIRMED"))
                .andExpect(jsonPath("$[1].occurredAt").value("2026-12-21T08:00:00Z"));

        List<BookingEvent> events = eventsFor(bookingId);
        assertThat(events)
                .extracting(BookingEvent::getEventType)
                .containsExactly(BookingEventType.CREATED, BookingEventType.CONFIRMED);
        assertThat(events.get(0).getOccurredAt()).isEqualTo(events.get(1).getOccurredAt());
        assertThat(events.get(0).getId()).isLessThan(events.get(1).getId());
        assertEventAndNotificationCounts(2);
    }

    @Test
    void notificationsAreEmittedOncePerPersistedEventWithMetadataAndNoPersonalData()
            throws Exception {
        UUID resourceId = createResource("Cancha Notificaciones");
        UUID bookingId = createPending(resourceId, slot(MONDAY, 10));

        clock.advance(Duration.ofMinutes(1));
        confirm(bookingId, EMAIL_NORMALIZED).andExpect(status().isOk());

        clock.advance(Duration.ofMinutes(1));
        reschedule(bookingId, slot(MONDAY, 11), EMAIL_NORMALIZED).andExpect(status().isOk());

        clock.advance(Duration.ofMinutes(1));
        cancel(bookingId, EMAIL_NORMALIZED).andExpect(status().isOk());

        ArgumentCaptor<BookingNotification> captor =
                ArgumentCaptor.forClass(BookingNotification.class);
        verify(notificationPort, times(4)).notify(captor.capture());
        verifyNoMoreInteractions(notificationPort);

        List<BookingNotification> notifications = captor.getAllValues();
        assertThat(notifications)
                .extracting(BookingNotification::eventType)
                .containsExactly(
                        BookingEventType.CREATED,
                        BookingEventType.CONFIRMED,
                        BookingEventType.RESCHEDULED,
                        BookingEventType.CANCELLED);
        assertThat(notifications).allSatisfy(notification -> {
            assertThat(notification.bookingId()).isEqualTo(bookingId);
            assertThat(notification.resourceId()).isEqualTo(resourceId);
        });
        assertNotification(
                notifications.get(0), bookingId, resourceId, BookingEventType.CREATED,
                null, BookingStatus.PENDING, NOW, slot(MONDAY, 10), slot(MONDAY, 11),
                null, null);
        assertNotification(
                notifications.get(1), bookingId, resourceId, BookingEventType.CONFIRMED,
                BookingStatus.PENDING, BookingStatus.CONFIRMED, NOW.plus(Duration.ofMinutes(1)),
                slot(MONDAY, 10), slot(MONDAY, 11), null, null);
        assertNotification(
                notifications.get(2), bookingId, resourceId, BookingEventType.RESCHEDULED,
                BookingStatus.CONFIRMED, BookingStatus.CONFIRMED,
                NOW.plus(Duration.ofMinutes(2)),
                slot(MONDAY, 11), slot(MONDAY, 12),
                slot(MONDAY, 10), slot(MONDAY, 11));
        assertNotification(
                notifications.get(3), bookingId, resourceId, BookingEventType.CANCELLED,
                BookingStatus.CONFIRMED, BookingStatus.CANCELLED,
                NOW.plus(Duration.ofMinutes(3)),
                slot(MONDAY, 11), slot(MONDAY, 12), null, null);
        assertNoPersonalData(notifications.toString());
    }

    @Test
    void idempotentAndRejectedOperationsDoNotCreateEventsOrNotifications() throws Exception {
        UUID resourceId = createResource("Cancha Idempotencia");
        UUID bookingA = createPending(resourceId, slot(MONDAY, 10), EMAIL);
        assertEventAndNotificationCounts(1);

        confirm(bookingA, EMAIL_NORMALIZED).andExpect(status().isOk());
        assertEventAndNotificationCounts(2);
        confirm(bookingA, EMAIL_NORMALIZED).andExpect(status().isOk());
        assertEventAndNotificationCounts(2);

        cancel(bookingA, EMAIL_NORMALIZED).andExpect(status().isOk());
        assertEventAndNotificationCounts(3);
        cancel(bookingA, EMAIL_NORMALIZED).andExpect(status().isOk());
        assertEventAndNotificationCounts(3);

        UUID bookingB = createPending(
                resourceId, slot(MONDAY, 11), "Luis", "luis@example.com", null, null);
        assertEventAndNotificationCounts(4);
        confirm(bookingB, "luis@example.com").andExpect(status().isOk());
        assertEventAndNotificationCounts(5);
        reschedule(bookingB, slot(MONDAY, 11), "luis@example.com")
                .andExpect(status().isOk());
        assertEventAndNotificationCounts(5);

        confirm(bookingB, "otro@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"));
        cancel(bookingB, "otro@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"));
        reschedule(bookingB, slot(MONDAY, 9), "otro@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"));
        assertEventAndNotificationCounts(5);

        confirm(bookingA, EMAIL_NORMALIZED)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));
        reschedule(bookingA, slot(MONDAY, 11), EMAIL_NORMALIZED)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_BOOKING_STATE"));
        assertEventAndNotificationCounts(5);

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(resourceId, slot(TUESDAY, 10), "   ", "no-es-email")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, slot(MONDAY, 11), "Otro", "otro@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        assertEventAndNotificationCounts(5);

        UUID bookingC = createPending(
                resourceId, slot(MONDAY, 9), "Carla", "carla@example.com", null, null);
        assertEventAndNotificationCounts(6);
        confirm(bookingC, "carla@example.com").andExpect(status().isOk());
        assertEventAndNotificationCounts(7);
        reschedule(bookingC, slot(MONDAY, 11), "carla@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"));
        assertEventAndNotificationCounts(7);

        UUID bookingD = createPending(
                resourceId, slot(MONDAY, 10), "Diego", "diego@example.com", null, null);
        assertEventAndNotificationCounts(8);
        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, slot(TUESDAY, 10), "Diego", "diego@example.com")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PENDING_BOOKING_LIMIT_EXCEEDED"));
        assertEventAndNotificationCounts(8);

        UUID inactiveResourceId = createResource("Cancha Inactiva Rechazo");
        UUID bookingE = createPending(
                inactiveResourceId, slot(MONDAY, 10), "Inés", "ines@example.com", null, null);
        assertEventAndNotificationCounts(9);
        deactivateDirectly(inactiveResourceId);
        confirm(bookingE, "ines@example.com")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESOURCE_INACTIVE"));
        assertEventAndNotificationCounts(9);

        assertThat(eventsFor(bookingA)).hasSize(3);
        assertThat(eventsFor(bookingB)).hasSize(2);
        assertThat(eventsFor(bookingC)).hasSize(2);
        assertThat(eventsFor(bookingD)).hasSize(1);
        assertThat(eventsFor(bookingE)).hasSize(1);
        assertThat(reload(bookingA).getStatus()).isEqualTo(BookingStatus.CANCELLED);
        assertThat(reload(bookingB).getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(reload(bookingB).getStartAt()).isEqualTo(slot(MONDAY, 11));
        assertThat(reload(bookingC).getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(reload(bookingD).getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(reload(bookingE).getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void externalTransactionRollbackLeavesNoBookingEventOrNotification() {
        UUID resourceId = createResource("Cancha Rollback Externo");
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

        UUID rolledBackId = transactionTemplate.execute(status -> {
            BookingResponse created = bookingService.create(new CreateBookingRequest(
                    resourceId,
                    slot(MONDAY, 10),
                    CLIENT_NAME,
                    EMAIL,
                    PHONE,
                    NOTE));
            status.setRollbackOnly();
            return created.id();
        });

        assertThat(rolledBackId).isNotNull();
        assertThat(bookingRepository.findById(rolledBackId)).isEmpty();
        assertThat(bookingRepository.count()).isZero();
        assertEventAndNotificationCounts(0);
        verifyNoInteractions(notificationPort);
    }

    @Test
    void lazyExpirationEventAndNotificationSurviveWhenCallingOperationFails() throws Exception {
        UUID resourceId = createResource("Cancha Expiración Fallida");
        UUID bookingId = createPending(resourceId, slot(MONDAY, 10));
        clock.setInstant(Instant.parse("2026-12-21T08:05:00Z"));

        confirm(bookingId, "otro@example.com")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_MISMATCH"));

        Booking expired = reload(bookingId);
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));

        List<BookingEvent> events = eventsFor(bookingId);
        assertThat(events)
                .extracting(BookingEvent::getEventType)
                .containsExactly(BookingEventType.CREATED, BookingEventType.EXPIRED);
        assertThat(events.get(1).getFromStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(events.get(1).getToStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(events.get(1).getOccurredAt())
                .isEqualTo(Instant.parse("2026-12-21T08:05:00Z"));

        ArgumentCaptor<BookingNotification> captor =
                ArgumentCaptor.forClass(BookingNotification.class);
        verify(notificationPort, times(2)).notify(captor.capture());
        verifyNoMoreInteractions(notificationPort);
        assertNotification(
                captor.getAllValues().get(1), bookingId, resourceId, BookingEventType.EXPIRED,
                BookingStatus.PENDING, BookingStatus.EXPIRED,
                Instant.parse("2026-12-21T08:05:00Z"),
                slot(MONDAY, 10), slot(MONDAY, 11), null, null);
        assertNoPersonalData(captor.getAllValues().toString());
    }

    @Test
    void lazyExpirationInRequiresNewSurvivesCallerTransactionRollback() throws Exception {
        UUID resourceId = createResource("Cancha Expiración Rollback");
        UUID bookingId = createPending(resourceId, slot(MONDAY, 10));
        Instant expirationTime = Instant.parse("2026-12-21T08:05:00Z");
        clock.setInstant(expirationTime);

        TransactionTemplate callerTransaction = new TransactionTemplate(transactionManager);
        callerTransaction.executeWithoutResult(status -> {
            pendingBookingExpirationService.expireForEmail(EMAIL_NORMALIZED, expirationTime);
            status.setRollbackOnly();
        });

        Booking expired = reload(bookingId);
        assertThat(expired.getStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(expired.getExpiredAt()).isEqualTo(expirationTime);

        List<BookingEvent> events = eventsFor(bookingId);
        assertThat(events)
                .extracting(BookingEvent::getEventType)
                .containsExactly(BookingEventType.CREATED, BookingEventType.EXPIRED);
        assertThat(events.get(1).getOccurredAt()).isEqualTo(expirationTime);

        ArgumentCaptor<BookingNotification> captor =
                ArgumentCaptor.forClass(BookingNotification.class);
        verify(notificationPort, times(2)).notify(captor.capture());
        verifyNoMoreInteractions(notificationPort);
        assertNotification(
                captor.getAllValues().get(1), bookingId, resourceId, BookingEventType.EXPIRED,
                BookingStatus.PENDING, BookingStatus.EXPIRED, expirationTime,
                slot(MONDAY, 10), slot(MONDAY, 11), null, null);
    }

    @Test
    void notificationPortFailureKeepsBookingAndEventAndLogsWithoutPersonalData() throws Exception {
        UUID resourceId = createResource("Cancha Fallo Notificación");
        Logger recorderLogger = (Logger) LoggerFactory.getLogger(BookingHistoryRecorder.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        recorderLogger.addAppender(appender);
        try {
            String personalFailureMessage =
                    "Fallo para " + CLIENT_NAME + " " + EMAIL + " " + PHONE + " " + NOTE;
            doThrow(new IllegalStateException(personalFailureMessage))
                    .when(notificationPort)
                    .notify(any(BookingNotification.class));

            MvcResult created = mockMvc.perform(post("/api/v1/bookings")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(bookingBody(resourceId, slot(MONDAY, 10))))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("PENDING"))
                    .andExpect(jsonPath("$.clientName").value(CLIENT_NAME))
                    .andReturn();
            UUID bookingId = bookingId(created);

            Booking persisted = reload(bookingId);
            assertThat(persisted.getStatus()).isEqualTo(BookingStatus.PENDING);
            List<BookingEvent> events = eventsFor(bookingId);
            assertThat(events).singleElement().satisfies(event -> {
                assertThat(event.getEventType()).isEqualTo(BookingEventType.CREATED);
                assertThat(event.getFromStatus()).isNull();
                assertThat(event.getToStatus()).isEqualTo(BookingStatus.PENDING);
                assertThat(event.getResourceId()).isEqualTo(resourceId);
            });

            verify(notificationPort).notify(any(BookingNotification.class));
            verifyNoMoreInteractions(notificationPort);

            assertThat(appender.list).hasSize(1);
            ILoggingEvent failureLog = appender.list.get(0);
            assertThat(failureLog.getLevel()).isEqualTo(Level.ERROR);
            assertThat(failureLog.getFormattedMessage())
                    .isEqualTo("Booking lifecycle notification failed");
            assertThat(failureLog.getThrowableProxy()).isNull();
            Map<String, Object> keyValues = keyValues(failureLog);
            assertThat(keyValues)
                    .containsEntry("notificationType", "BOOKING_LIFECYCLE")
                    .containsEntry("eventType", "CREATED")
                    .containsEntry("bookingId", bookingId.toString())
                    .containsEntry("resourceId", resourceId.toString())
                    .containsEntry("toStatus", "PENDING")
                    .containsEntry("occurredAt", NOW.toString())
                    .containsEntry("startAt", slot(MONDAY, 10).toString())
                    .containsEntry("endAt", slot(MONDAY, 11).toString())
                    .containsEntry(
                            "exceptionType", IllegalStateException.class.getName());
            assertThat(keyValues).containsKey("fromStatus");
            assertThat(keyValues.get("fromStatus")).isNull();
            assertThat(keyValues).doesNotContainKeys(
                    "previousStartAt", "previousEndAt", "clientName", "email", "phone", "note");
            assertNoPersonalData(failureLog.getFormattedMessage());
            assertNoPersonalData(keyValues.values().toString());
        } finally {
            recorderLogger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void cancelledAndExpiredBookingsExposeDetailWithContactDataAndHistoryWithoutIt()
            throws Exception {
        UUID resourceId = createResource("Cancha Auditoría");
        UUID cancelledId = createPending(resourceId, slot(MONDAY, 9));
        clock.advance(Duration.ofMinutes(1));
        cancel(cancelledId, EMAIL_NORMALIZED).andExpect(status().isOk());

        UUID expiredId = createPending(
                resourceId, slot(MONDAY, 10), "Luis", "luis@example.com",
                "+5491198765432", "Control");
        clock.setInstant(Instant.parse("2026-12-21T08:06:00Z"));
        mockMvc.perform(get("/api/v1/resources/{resourceId}/bookings", resourceId)
                        .param("from", "2026-12-21")
                        .param("to", "2026-12-21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}", cancelledId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", aMapWithSize(16)))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.clientName").value(CLIENT_NAME))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.phone").value(PHONE))
                .andExpect(jsonPath("$.note").value(NOTE))
                .andExpect(jsonPath("$.cancelledAt").value("2026-12-21T08:01:00Z"));
        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", cancelledId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].eventType").value("CREATED"))
                .andExpect(jsonPath("$[1].eventType").value("CANCELLED"))
                .andExpect(jsonPath("$[1].fromStatus").value("PENDING"))
                .andExpect(jsonPath("$[1].toStatus").value("CANCELLED"))
                .andExpect(content().string(not(containsString(CLIENT_NAME))))
                .andExpect(content().string(not(containsString(EMAIL))))
                .andExpect(content().string(not(containsString(PHONE))))
                .andExpect(content().string(not(containsString(NOTE))));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}", expiredId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXPIRED"))
                .andExpect(jsonPath("$.expiredAt").value("2026-12-21T08:06:00Z"))
                .andExpect(jsonPath("$.clientName").value("Luis"))
                .andExpect(jsonPath("$.email").value("luis@example.com"))
                .andExpect(jsonPath("$.phone").value("+5491198765432"))
                .andExpect(jsonPath("$.note").value("Control"));
        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", expiredId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].eventType").value("CREATED"))
                .andExpect(jsonPath("$[1].eventType").value("EXPIRED"))
                .andExpect(jsonPath("$[1].occurredAt").value("2026-12-21T08:06:00Z"))
                .andExpect(jsonPath("$[1].fromStatus").value("PENDING"))
                .andExpect(jsonPath("$[1].toStatus").value("EXPIRED"))
                .andExpect(content().string(not(containsString("Luis"))))
                .andExpect(content().string(not(containsString("luis@example.com"))))
                .andExpect(content().string(not(containsString("+5491198765432"))))
                .andExpect(content().string(not(containsString("Control"))));
    }

    @Test
    void inactiveResourceBookingsRemainQueryableForAudit() throws Exception {
        UUID resourceId = createResource("Cancha Inactiva Auditoría");
        UUID cancelledId = createPending(resourceId, slot(MONDAY, 9));
        clock.advance(Duration.ofMinutes(1));
        cancel(cancelledId, EMAIL_NORMALIZED).andExpect(status().isOk());

        UUID expiringId = createPending(
                resourceId, slot(MONDAY, 10), "Luis", "luis@example.com", null, null);
        clock.setInstant(Instant.parse("2026-12-21T08:06:00Z"));
        mockMvc.perform(post("/api/v1/resources/{id}/deactivate", resourceId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}", cancelledId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", cancelledId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].eventType").value("CANCELLED"));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}", expiringId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXPIRED"))
                .andExpect(jsonPath("$.expiredAt").value("2026-12-21T08:06:00Z"));
        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", expiringId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].eventType").value("EXPIRED"));
    }

    @Test
    void legacyBookingWithoutEventsReturnsEmptyHistoryAndMissingBookingsReturnUniform404()
            throws Exception {
        UUID resourceId = createResource("Cancha Legacy");
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        UUID legacyId = transactionTemplate.execute(status -> {
            Resource resource = resourceRepository.findById(resourceId).orElseThrow();
            Booking booking = new Booking(
                    resource,
                    slot(MONDAY, 10),
                    slot(MONDAY, 11),
                    CLIENT_NAME,
                    EMAIL,
                    EMAIL_NORMALIZED,
                    PHONE,
                    NOTE,
                    Duration.ofMinutes(5),
                    NOW);
            return bookingRepository.saveAndFlush(booking).getId();
        });
        assertThat(legacyId).isNotNull();

        mockMvc.perform(get("/api/v1/bookings/{bookingId}", legacyId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.clientName").value(CLIENT_NAME))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.phone").value(PHONE))
                .andExpect(jsonPath("$.note").value(NOTE));
        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", legacyId))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
        assertThat(eventsFor(legacyId)).isEmpty();
        verifyNoInteractions(notificationPort);

        UUID missingId = UUID.randomUUID();
        mockMvc.perform(get("/api/v1/bookings/{bookingId}", missingId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$", aMapWithSize(5)))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"))
                .andExpect(jsonPath("$.message")
                        .value("No se encontró la reserva con id '" + missingId + "'."))
                .andExpect(jsonPath("$.path").value("/api/v1/bookings/" + missingId))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist())
                .andExpect(content().string(not(containsString(CLIENT_NAME))))
                .andExpect(content().string(not(containsString(EMAIL))));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", missingId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$", aMapWithSize(5)))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("BOOKING_NOT_FOUND"))
                .andExpect(jsonPath("$.message")
                        .value("No se encontró la reserva con id '" + missingId + "'."))
                .andExpect(jsonPath("$.path")
                        .value("/api/v1/bookings/" + missingId + "/history"))
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.suggestedSlot").doesNotExist());
    }

    @Test
    void readOnlyQueriesDoNotExpireDuePendingBookingOrGenerateEventsOrNotifications()
            throws Exception {
        UUID resourceId = createResource("Cancha Solo Lectura");
        UUID bookingId = createPending(resourceId, slot(MONDAY, 10));
        assertEventAndNotificationCounts(1);

        clock.setInstant(Instant.parse("2026-12-21T08:06:00Z"));

        mockMvc.perform(get("/api/v1/bookings/{bookingId}", bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-21T08:05:00Z"))
                .andExpect(jsonPath("$.expiredAt").value(nullValue()))
                .andExpect(jsonPath("$.clientName").value(CLIENT_NAME))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.phone").value(PHONE))
                .andExpect(jsonPath("$.note").value(NOTE));
        mockMvc.perform(get("/api/v1/bookings/{bookingId}/history", bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].eventType").value("CREATED"))
                .andExpect(jsonPath("$[0].toStatus").value("PENDING"));

        Booking stillPending = reload(bookingId);
        assertThat(stillPending.getStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(stillPending.getExpiredAt()).isNull();
        assertThat(eventsFor(bookingId))
                .extracting(BookingEvent::getEventType)
                .containsExactly(BookingEventType.CREATED);
        assertEventAndNotificationCounts(1);
    }

    private UUID createResource(String name) {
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

    private static List<ScheduleWindowRequest> allDaysSchedule() {
        return Arrays.stream(DayOfWeek.values())
                .map(day -> new ScheduleWindowRequest(
                        day, LocalTime.of(9, 0), LocalTime.of(12, 0)))
                .toList();
    }

    private static Instant slot(LocalDate date, int hour) {
        return date.atTime(hour, 0).toInstant(ZoneOffset.UTC);
    }

    private static String bookingBody(UUID resourceId, Instant startAt) {
        return bookingBody(resourceId, startAt, CLIENT_NAME, EMAIL, PHONE, NOTE);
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

    private UUID createPending(UUID resourceId, Instant startAt) throws Exception {
        return createPending(resourceId, startAt, CLIENT_NAME, EMAIL, PHONE, NOTE);
    }

    private UUID createPending(UUID resourceId, Instant startAt, String email) throws Exception {
        return createPending(resourceId, startAt, CLIENT_NAME, email, PHONE, NOTE);
    }

    private UUID createPending(
            UUID resourceId,
            Instant startAt,
            String clientName,
            String email,
            String phone,
            String note) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bookingBody(
                                resourceId, startAt, clientName, email, phone, note)))
                .andExpect(status().isCreated())
                .andReturn();
        return bookingId(result);
    }

    private static UUID bookingId(MvcResult result) throws Exception {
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

    private ResultActions reschedule(UUID bookingId, Instant startAt, String email)
            throws Exception {
        return mockMvc.perform(post("/api/v1/bookings/{bookingId}/reschedule", bookingId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(rescheduleBody(startAt, email)));
    }

    private Booking reload(UUID bookingId) {
        return bookingRepository.findById(bookingId).orElseThrow();
    }

    private List<BookingEvent> eventsFor(UUID bookingId) {
        return bookingEventRepository.findByBookingIdOrderByOccurredAtAscIdAsc(bookingId);
    }

    private long eventCount() {
        Long count = jdbcTemplate.queryForObject(
                "select count(*) from booking_events", Long.class);
        return count == null ? 0 : count;
    }

    private void assertEventAndNotificationCounts(int expected) {
        assertThat(eventCount()).isEqualTo(expected);
        verify(notificationPort, times(expected)).notify(any(BookingNotification.class));
    }

    private void deactivateDirectly(UUID resourceId) {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.executeWithoutResult(status -> {
            Resource resource = resourceRepository.findById(resourceId).orElseThrow();
            resource.deactivate(clock.instant());
        });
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

    private static void assertNoPersonalData(String value) {
        assertThat(value)
                .doesNotContain(CLIENT_NAME)
                .doesNotContain(EMAIL)
                .doesNotContain(EMAIL_NORMALIZED)
                .doesNotContain(PHONE)
                .doesNotContain(NOTE);
    }

    private static Map<String, Object> keyValues(ILoggingEvent event) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (event.getKeyValuePairs() != null) {
            for (KeyValuePair pair : event.getKeyValuePairs()) {
                values.put(pair.key, pair.value);
            }
        }
        return values;
    }
}
