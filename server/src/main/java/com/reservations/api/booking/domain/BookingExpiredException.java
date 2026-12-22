package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

public class BookingExpiredException extends ApiException {

    public BookingExpiredException() {
        super(ErrorCode.BOOKING_EXPIRED, HttpStatus.CONFLICT,
                "El bloqueo temporal ha expirado.");
    }
}
