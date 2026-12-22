package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import com.reservations.api.shared.error.FieldViolation;
import org.springframework.http.HttpStatus;

import java.util.List;

public class InvalidSlotException extends ApiException {

    public InvalidSlotException() {
        super(
                ErrorCode.INVALID_SLOT,
                HttpStatus.BAD_REQUEST,
                "El turno solicitado no es válido o no está disponible para reservar.",
                List.of(new FieldViolation(
                        "startAt",
                        "El turno solicitado no es válido o no está disponible para reservar.")));
    }
}
