package com.reservations.api.resource.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import org.springframework.http.HttpStatus;

public class InvalidScheduleException extends ApiException {

    public InvalidScheduleException(String message) {
        super(ErrorCode.INVALID_SCHEDULE, HttpStatus.BAD_REQUEST, message);
    }
}
