package com.reservations.api.booking.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingEvent;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.notification.BookingNotification;
import com.reservations.api.booking.notification.BookingNotificationPort;
import com.reservations.api.booking.repository.BookingEventRepository;
import com.reservations.api.resource.domain.Resource;
import com.reservations.api.resource.domain.ResourceType;
import com.reservations.api.resource.domain.ScheduleWindow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.slf4j.event.KeyValuePair;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingHistoryRecorderTest {

    private static final Instant NOW = Instant.parse("2026-12-21T08:00:00Z");
    private static final Duration SLOT_DURATION = Duration.ofMinutes(30);
    private static final Duration PENDING_EXPIRATION = Duration.ofMinutes(5);

    @Mock
    private BookingEventRepository bookingEventRepository;

    @Mock
    private BookingNotificationPort notificationPort;

    private BookingHistoryRecorder recorder;
    private Logger recorderLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        recorder = new BookingHistoryRecorder(bookingEventRepository, notificationPort);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        if (recorderLogger != null) {
            recorderLogger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void recordRequiresActiveTransactionSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
        Booking booking = pendingBooking();

        assertThatThrownBy(() -> recorder.record(
                booking, BookingEventType.CREATED, null, NOW, null, null))
                .isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(bookingEventRepository, notificationPort);
    }

    @Test
    void recordPersistsCreatedEventAndNotifiesOnlyOnceAfterCommit() {
        Booking booking = pendingBooking();
        Instant occurredAt = NOW.plusSeconds(5);

        recorder.record(booking, BookingEventType.CREATED, null, occurredAt, null, null);

        ArgumentCaptor<BookingEvent> eventCaptor = ArgumentCaptor.forClass(BookingEvent.class);
        verify(bookingEventRepository).save(eventCaptor.capture());
        BookingEvent event = eventCaptor.getValue();
        assertThat(event.getBooking()).isSameAs(booking);
        assertThat(event.getResourceId()).isEqualTo(booking.getResource().getId());
        assertThat(event.getEventType()).isEqualTo(BookingEventType.CREATED);
        assertThat(event.getOccurredAt()).isEqualTo(occurredAt);
        assertThat(event.getFromStatus()).isNull();
        assertThat(event.getToStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(event.getStartAt()).isEqualTo(booking.getStartAt());
        assertThat(event.getEndAt()).isEqualTo(booking.getEndAt());
        assertThat(event.getPreviousStartAt()).isNull();
        assertThat(event.getPreviousEndAt()).isNull();
        verifyNoInteractions(notificationPort);

        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
        assertThat(synchronizations).hasSize(1);

        synchronizations.get(0).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        verifyNoInteractions(notificationPort);

        synchronizations.get(0).afterCommit();

        ArgumentCaptor<BookingNotification> notificationCaptor =
                ArgumentCaptor.forClass(BookingNotification.class);
        verify(notificationPort).notify(notificationCaptor.capture());
        verifyNoMoreInteractions(notificationPort);
        BookingNotification notification = notificationCaptor.getValue();
        assertThat(notification.eventType()).isEqualTo(BookingEventType.CREATED);
        assertThat(notification.bookingId()).isEqualTo(booking.getId());
        assertThat(notification.resourceId()).isEqualTo(booking.getResource().getId());
        assertThat(notification.fromStatus()).isNull();
        assertThat(notification.toStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(notification.occurredAt()).isEqualTo(occurredAt);
        assertThat(notification.startAt()).isEqualTo(booking.getStartAt());
        assertThat(notification.endAt()).isEqualTo(booking.getEndAt());
        assertThat(notification.previousStartAt()).isNull();
        assertThat(notification.previousEndAt()).isNull();
    }

    @Test
    void recordRescheduledKeepsPreviousAndNewSlotSnapshotsInEventAndNotification() {
        Booking booking = confirmedBooking();
        Instant previousStartAt = booking.getStartAt();
        Instant previousEndAt = booking.getEndAt();
        Instant newStartAt = previousStartAt.plus(Duration.ofHours(2));
        Instant newEndAt = newStartAt.plus(SLOT_DURATION);
        Instant occurredAt = NOW.plusSeconds(30);
        booking.reschedule(newStartAt, newEndAt, occurredAt);

        recorder.record(
                booking,
                BookingEventType.RESCHEDULED,
                BookingStatus.CONFIRMED,
                occurredAt,
                previousStartAt,
                previousEndAt);

        ArgumentCaptor<BookingEvent> eventCaptor = ArgumentCaptor.forClass(BookingEvent.class);
        verify(bookingEventRepository).save(eventCaptor.capture());
        BookingEvent event = eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo(BookingEventType.RESCHEDULED);
        assertThat(event.getFromStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(event.getToStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(event.getOccurredAt()).isEqualTo(occurredAt);
        assertThat(event.getStartAt()).isEqualTo(newStartAt);
        assertThat(event.getEndAt()).isEqualTo(newEndAt);
        assertThat(event.getPreviousStartAt()).isEqualTo(previousStartAt);
        assertThat(event.getPreviousEndAt()).isEqualTo(previousEndAt);
        verifyNoInteractions(notificationPort);

        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
        assertThat(synchronizations).hasSize(1);
        synchronizations.get(0).afterCommit();

        ArgumentCaptor<BookingNotification> notificationCaptor =
                ArgumentCaptor.forClass(BookingNotification.class);
        verify(notificationPort).notify(notificationCaptor.capture());
        verifyNoMoreInteractions(notificationPort);
        BookingNotification notification = notificationCaptor.getValue();
        assertThat(notification.eventType()).isEqualTo(BookingEventType.RESCHEDULED);
        assertThat(notification.bookingId()).isEqualTo(booking.getId());
        assertThat(notification.resourceId()).isEqualTo(booking.getResource().getId());
        assertThat(notification.fromStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(notification.toStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(notification.occurredAt()).isEqualTo(occurredAt);
        assertThat(notification.startAt()).isEqualTo(newStartAt);
        assertThat(notification.endAt()).isEqualTo(newEndAt);
        assertThat(notification.previousStartAt()).isEqualTo(previousStartAt);
        assertThat(notification.previousEndAt()).isEqualTo(previousEndAt);
    }

    @Test
    void recordDoesNotNotifyWhenEventPersistenceFails() {
        Booking booking = pendingBooking();
        when(bookingEventRepository.save(any(BookingEvent.class)))
                .thenThrow(new DataIntegrityViolationException("booking_events insert failed"));

        assertThatThrownBy(() -> recorder.record(
                booking, BookingEventType.CREATED, null, NOW, null, null))
                .isInstanceOf(DataIntegrityViolationException.class);

        verify(bookingEventRepository).save(any(BookingEvent.class));
        verifyNoInteractions(notificationPort);
        assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
    }

    @Test
    void recordIsolatesPortFailureAndLogsMetadataWithoutPersonalData() {
        attachLogCapture();
        Booking booking = pendingBooking();
        Instant occurredAt = NOW.plusSeconds(5);
        String personalMessage = "Ana ana@example.com 555-1234 secret note";
        doThrow(new IllegalStateException(personalMessage))
                .when(notificationPort)
                .notify(any(BookingNotification.class));

        recorder.record(booking, BookingEventType.CREATED, null, occurredAt, null, null);
        List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
        assertThat(synchronizations).hasSize(1);

        assertThatCode(() -> synchronizations.get(0).afterCommit()).doesNotThrowAnyException();

        verify(notificationPort).notify(any(BookingNotification.class));
        assertThat(appender.list).hasSize(1);
        ILoggingEvent logEvent = appender.list.get(0);
        assertThat(logEvent.getLevel()).isEqualTo(Level.ERROR);
        Map<String, Object> keyValues = keyValues(logEvent);
        assertThat(keyValues)
                .containsEntry("notificationType", "BOOKING_LIFECYCLE")
                .containsEntry("eventType", "CREATED")
                .containsEntry("bookingId", booking.getId().toString())
                .containsEntry("resourceId", booking.getResource().getId().toString())
                .containsEntry("toStatus", "PENDING")
                .containsEntry("occurredAt", occurredAt.toString())
                .containsEntry("startAt", booking.getStartAt().toString())
                .containsEntry("endAt", booking.getEndAt().toString())
                .containsEntry("exceptionType", IllegalStateException.class.getName());
        assertThat(keyValues).containsKey("fromStatus");
        assertThat(keyValues.get("fromStatus")).isNull();
        assertThat(keyValues).doesNotContainKeys(
                "previousStartAt", "previousEndAt", "clientName", "email", "phone", "note");
        assertThat(logEvent.getThrowableProxy()).isNull();
        assertThat(logEvent.getFormattedMessage())
                .doesNotContain("Ana")
                .doesNotContain("ana@example.com")
                .doesNotContain("555-1234")
                .doesNotContain("secret note");
        assertThat(keyValues.values().toString())
                .doesNotContain("Ana")
                .doesNotContain("ana@example.com")
                .doesNotContain("555-1234")
                .doesNotContain("secret note");
    }

    private Booking pendingBooking() {
        Resource resource = new Resource(
                "Cancha 1",
                "cancha 1",
                ResourceType.COURT,
                10,
                null,
                null,
                "UTC",
                60,
                10,
                List.of(new ScheduleWindow(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(18, 0))),
                NOW);
        return new Booking(
                resource,
                NOW.plus(Duration.ofHours(2)),
                NOW.plus(Duration.ofHours(2)).plus(SLOT_DURATION),
                "Ana",
                "ana@example.com",
                "ana@example.com",
                "555-1234",
                "secret note",
                PENDING_EXPIRATION,
                NOW);
    }

    private Booking confirmedBooking() {
        Booking booking = pendingBooking();
        booking.confirm(NOW.plusSeconds(1));
        return booking;
    }

    private void attachLogCapture() {
        recorderLogger = (Logger) LoggerFactory.getLogger(BookingHistoryRecorder.class);
        appender = new ListAppender<>();
        appender.start();
        recorderLogger.addAppender(appender);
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
