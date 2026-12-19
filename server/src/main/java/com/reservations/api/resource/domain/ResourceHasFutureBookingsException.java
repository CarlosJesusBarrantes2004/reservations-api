package com.reservations.api.resource.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

import java.util.UUID;

public class ResourceHasFutureBookingsException extends ApiException {

    public ResourceHasFutureBookingsException(UUID resourceId) {
        super(ErrorCode.RESOURCE_HAS_FUTURE_BOOKINGS, HttpStatus.CONFLICT,
                "No se puede desactivar el recurso con id '" + resourceId + "' porque tiene reservas futuras.");
    }
}
