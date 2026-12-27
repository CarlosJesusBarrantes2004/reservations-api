package com.reservations.api.booking.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class LoggingBookingNotificationAdapter implements BookingNotificationPort {

    private static final String NOTIFICATION_TYPE = "BOOKING_LIFECYCLE";

    private static final Logger log =
            LoggerFactory.getLogger(LoggingBookingNotificationAdapter.class);

    @Override
    public void notify(BookingNotification notification) {
        Objects.requireNonNull(notification, "notification must not be null");
        LoggingEventBuilder builder = log.atInfo();
        addMetadata(builder, notification);
        builder.log("Booking lifecycle notification");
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
