package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

public class PendingBookingLimitExceededException extends ApiException {

    public PendingBookingLimitExceededException() {
        super(ErrorCode.PENDING_BOOKING_LIMIT_EXCEEDED, HttpStatus.CONFLICT,
                "Ya existe un bloqueo temporal vigente para este email.");
    }
}
