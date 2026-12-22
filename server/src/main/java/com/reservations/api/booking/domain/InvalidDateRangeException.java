package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import com.reservations.api.shared.error.FieldViolation;
import org.springframework.http.HttpStatus;

import java.util.List;

public class InvalidDateRangeException extends ApiException {

    public InvalidDateRangeException() {
        super(
                ErrorCode.INVALID_DATE_RANGE,
                HttpStatus.BAD_REQUEST,
                "El rango de fechas no es válido.",
                List.of(
                        new FieldViolation("from", "El rango de fechas no es válido."),
                        new FieldViolation("to", "El rango de fechas no es válido.")));
    }
}
