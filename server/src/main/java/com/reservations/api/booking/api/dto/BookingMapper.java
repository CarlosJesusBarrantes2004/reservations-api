package com.reservations.api.booking.api.dto;

import com.reservations.api.booking.domain.Booking;

public final class BookingMapper {

    private BookingMapper() {
    }

    public static BookingResponse toResponse(Booking booking) {
        return new BookingResponse(
                booking.getId(),
                booking.getStartAt(),
                booking.getEndAt(),
                booking.getStatus(),
                booking.getClientName(),
                booking.getEmail(),
                booking.getPhone(),
                booking.getNote(),
                booking.getExpiresAt(),
                booking.getExpiredAt(),
                booking.getCreatedAt(),
                booking.getConfirmedAt(),
                booking.getCancelledAt(),
                booking.getReprogrammedAt(),
                booking.getPreviousStartAt(),
                booking.getPreviousEndAt());
    }
}
