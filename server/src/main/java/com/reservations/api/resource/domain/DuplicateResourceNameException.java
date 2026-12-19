package com.reservations.api.resource.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

public class DuplicateResourceNameException extends ApiException {

    public DuplicateResourceNameException(String name) {
        super(ErrorCode.DUPLICATE_RESOURCE_NAME, HttpStatus.CONFLICT,
                "Ya existe un recurso con el nombre '" + name + "'.");
    }
}
