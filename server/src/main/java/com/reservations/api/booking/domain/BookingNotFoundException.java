package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

import java.util.UUID;

public class BookingNotFoundException extends ApiException {

    public BookingNotFoundException(UUID bookingId) {
        super(ErrorCode.BOOKING_NOT_FOUND, HttpStatus.NOT_FOUND,
                "No se encontró la reserva con id '" + bookingId + "'.");
    }
}
