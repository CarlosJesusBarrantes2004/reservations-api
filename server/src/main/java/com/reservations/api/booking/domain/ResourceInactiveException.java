package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

public class ResourceInactiveException extends ApiException {

    public ResourceInactiveException() {
        super(ErrorCode.RESOURCE_INACTIVE, HttpStatus.CONFLICT,
                "El recurso no está disponible para reservas.");
    }
}
