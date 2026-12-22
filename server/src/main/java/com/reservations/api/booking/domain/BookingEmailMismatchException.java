package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import com.reservations.api.shared.error.FieldViolation;
import org.springframework.http.HttpStatus;

import java.util.List;

public class BookingEmailMismatchException extends ApiException {

    public BookingEmailMismatchException() {
        super(
                ErrorCode.EMAIL_MISMATCH,
                HttpStatus.BAD_REQUEST,
                "El email no coincide con el registrado en la reserva.",
                List.of(new FieldViolation(
                        "email",
                        "El email no coincide con el registrado en la reserva.")));
    }
}
