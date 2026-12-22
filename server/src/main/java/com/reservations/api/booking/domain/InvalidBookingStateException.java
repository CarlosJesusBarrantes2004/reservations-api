package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

public class InvalidBookingStateException extends ApiException {

    public InvalidBookingStateException() {
        super(ErrorCode.INVALID_BOOKING_STATE, HttpStatus.CONFLICT,
                "La reserva no permite esta operación en su estado actual.");
    }
}
