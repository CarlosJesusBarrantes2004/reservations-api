package com.reservations.api.booking.service;

import com.reservations.api.booking.domain.Booking;
import com.reservations.api.booking.domain.BookingEvent;
import com.reservations.api.booking.domain.BookingEventType;
import com.reservations.api.booking.domain.BookingStatus;
import com.reservations.api.booking.notification.BookingNotification;
import com.reservations.api.booking.notification.BookingNotificationPort;
import com.reservations.api.booking.repository.BookingEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Objects;

@Service
public class BookingHistoryRecorder {

    private static final String NOTIFICATION_TYPE = "BOOKING_LIFECYCLE";

    private static final Logger log =
            LoggerFactory.getLogger(BookingHistoryRecorder.class);

    private final BookingEventRepository bookingEventRepository;
    private final BookingNotificationPort notificationPort;

    public BookingHistoryRecorder(
            BookingEventRepository bookingEventRepository,
            BookingNotificationPort notificationPort) {
        this.bookingEventRepository = bookingEventRepository;
        this.notificationPort = notificationPort;
    }

    public void record(
            Booking booking,
            BookingEventType eventType,
            BookingStatus fromStatus,
            Instant occurredAt,
            Instant previousStartAt,
            Instant previousEndAt) {
        Objects.requireNonNull(booking, "booking must not be null");
        Objects.requireNonNull(eventType, "eventType must not be null");
        Objects.requireNonNull(occurredAt, "occurredAt must not be null");
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException(
                    "Booking history events must be recorded within an active transaction");
        }
        BookingEvent event = new BookingEvent(
                booking,
                booking.getResource().getId(),
                eventType,
                occurredAt,
                fromStatus,
                booking.getStatus(),
                booking.getStartAt(),
                booking.getEndAt(),
                previousStartAt,
                previousEndAt);
        bookingEventRepository.save(event);
        BookingNotification notification = new BookingNotification(
                event.getEventType(),
                booking.getId(),
                event.getResourceId(),
                event.getFromStatus(),
                event.getToStatus(),
                event.getOccurredAt(),
                event.getStartAt(),
                event.getEndAt(),
                event.getPreviousStartAt(),
                event.getPreviousEndAt());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                notifyAfterCommit(notification);
            }
        });
    }

    private void notifyAfterCommit(BookingNotification notification) {
        try {
            notificationPort.notify(notification);
        } catch (RuntimeException ex) {
            LoggingEventBuilder builder = log.atError();
            addMetadata(builder, notification);
            builder.addKeyValue("exceptionType", ex.getClass().getName())
                    .log("Booking lifecycle notification failed");
        }
    }

    private static void addMetadata(LoggingEventBuilder builder, BookingNotification notification) {
        String fromStatus = notification.fromStatus() == null
                ? null
                : notification.fromStatus().name();
        builder.addKeyValue("notificationType", NOTIFICATION_TYPE)
                .addKeyValue("eventType", notification.eventType().name())
                .addKeyValue("bookingId", notification.bookingId().toString())
                .addKeyValue("resourceId", notification.resourceId().toString())
                .addKeyValue("fromStatus", fromStatus)
                .addKeyValue("toStatus", notification.toStatus().name())
                .addKeyValue("occurredAt", notification.occurredAt().toString())
                .addKeyValue("startAt", notification.startAt().toString())
                .addKeyValue("endAt", notification.endAt().toString());
        if (notification.previousStartAt() != null) {
            builder.addKeyValue("previousStartAt", notification.previousStartAt().toString());
        }
        if (notification.previousEndAt() != null) {
            builder.addKeyValue("previousEndAt", notification.previousEndAt().toString());
        }
    }
}
