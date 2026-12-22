package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

public class BookingAlreadyStartedException extends ApiException {

    public BookingAlreadyStartedException() {
        super(ErrorCode.BOOKING_ALREADY_STARTED, HttpStatus.CONFLICT,
                "El turno ya ha comenzado.");
    }
}
