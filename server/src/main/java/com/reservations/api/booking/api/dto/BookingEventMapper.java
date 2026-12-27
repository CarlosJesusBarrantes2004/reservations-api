package com.reservations.api.booking.api.dto;

import com.reservations.api.booking.domain.BookingEvent;

public final class BookingEventMapper {

    private BookingEventMapper() {
    }

    public static BookingEventResponse toResponse(BookingEvent event) {
        return new BookingEventResponse(
                event.getEventType(),
                event.getOccurredAt(),
                event.getFromStatus(),
                event.getToStatus(),
                event.getStartAt(),
                event.getEndAt(),
                event.getPreviousStartAt(),
                event.getPreviousEndAt());
    }
}
