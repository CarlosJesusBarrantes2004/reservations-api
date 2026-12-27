package com.reservations.api.booking.notification;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.event.KeyValuePair;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class LoggingBookingNotificationAdapterTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-21T08:00:00Z");
    private static final Instant START_AT = Instant.parse("2026-12-22T10:00:00Z");
    private static final Instant END_AT = Instant.parse("2026-12-22T10:30:00Z");
    private static final Instant PREVIOUS_START_AT = Instant.parse("2026-12-21T10:00:00Z");
    private static final Instant PREVIOUS_END_AT = Instant.parse("2026-12-21T10:30:00Z");

    private LoggingBookingNotificationAdapter adapter;
    private Logger adapterLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        adapter = new LoggingBookingNotificationAdapter();
        adapterLogger = (Logger) LoggerFactory.getLogger(LoggingBookingNotificationAdapter.class);
        appender = new ListAppender<>();
        appender.start();
        adapterLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        adapterLogger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void logsStructuredKeyValuesForRescheduledNotificationWithoutPersonalData() {
        UUID bookingId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        BookingNotification notification = new BookingNotification(
                BookingEventType.RESCHEDULED,
                bookingId,
                resourceId,
                BookingStatus.CONFIRMED,
                BookingStatus.CONFIRMED,
                OCCURRED_AT,
                START_AT,
                END_AT,
                PREVIOUS_START_AT,
                PREVIOUS_END_AT);

        adapter.notify(notification);

        assertThat(appender.list).hasSize(1);
        ILoggingEvent logEvent = appender.list.get(0);
        assertThat(logEvent.getLevel()).isEqualTo(Level.INFO);
        Map<String, Object> keyValues = keyValues(logEvent);
        assertThat(keyValues)
                .containsEntry("notificationType", "BOOKING_LIFECYCLE")
                .containsEntry("eventType", "RESCHEDULED")
                .containsEntry("bookingId", bookingId.toString())
                .containsEntry("resourceId", resourceId.toString())
                .containsEntry("fromStatus", "CONFIRMED")
                .containsEntry("toStatus", "CONFIRMED")
                .containsEntry("occurredAt", OCCURRED_AT.toString())
                .containsEntry("startAt", START_AT.toString())
                .containsEntry("endAt", END_AT.toString())
                .containsEntry("previousStartAt", PREVIOUS_START_AT.toString())
                .containsEntry("previousEndAt", PREVIOUS_END_AT.toString());
        assertThat(keyValues.keySet())
                .doesNotContain("clientName", "email", "phone", "note");
        assertNoPersonalData(logEvent);
    }

    @Test
    void logsNullOriginForCreatedAndOmitsPreviousSlotAndDoesNotThrow() {
        UUID bookingId = UUID.randomUUID();
        UUID resourceId = UUID.randomUUID();
        BookingNotification notification = new BookingNotification(
                BookingEventType.CREATED,
                bookingId,
                resourceId,
                null,
                BookingStatus.PENDING,
                OCCURRED_AT,
                START_AT,
                END_AT,
                null,
                null);

        assertThatCode(() -> adapter.notify(notification)).doesNotThrowAnyException();

        assertThat(appender.list).hasSize(1);
        ILoggingEvent logEvent = appender.list.get(0);
        Map<String, Object> keyValues = keyValues(logEvent);
        assertThat(keyValues)
                .containsEntry("notificationType", "BOOKING_LIFECYCLE")
                .containsEntry("eventType", "CREATED")
                .containsEntry("bookingId", bookingId.toString())
                .containsEntry("resourceId", resourceId.toString())
                .containsEntry("toStatus", "PENDING")
                .containsEntry("occurredAt", OCCURRED_AT.toString())
                .containsEntry("startAt", START_AT.toString())
                .containsEntry("endAt", END_AT.toString());
        assertThat(keyValues).containsKey("fromStatus");
        assertThat(keyValues.get("fromStatus")).isNull();
        assertThat(keyValues).doesNotContainKeys("previousStartAt", "previousEndAt");
        assertNoPersonalData(logEvent);
    }

    @Test
    void adapterIsASpringComponentImplementingNotificationPort() {
        assertThat(LoggingBookingNotificationAdapter.class)
                .isAssignableTo(BookingNotificationPort.class)
                .hasAnnotation(Component.class);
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

    private static void assertNoPersonalData(ILoggingEvent event) {
        String formatted = event.getFormattedMessage();
        assertThat(formatted).isNotNull();
        assertThat(formatted)
                .doesNotContain("Ana")
                .doesNotContain("ana@example.com")
                .doesNotContain("555-1234")
                .doesNotContain("secret note");
    }
}
