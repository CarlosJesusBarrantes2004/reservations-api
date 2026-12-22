package com.reservations.api.booking.domain;

import com.reservations.api.shared.error.ApiException;
import com.reservations.api.shared.error.ErrorCode;
import com.reservations.api.shared.error.SuggestedSlot;
import org.springframework.http.HttpStatus;

import java.util.List;

public class SlotUnavailableException extends ApiException {

    public SlotUnavailableException() {
        this(null);
    }

    public SlotUnavailableException(SuggestedSlot suggestedSlot) {
        super(
                ErrorCode.SLOT_NOT_AVAILABLE,
                HttpStatus.CONFLICT,
                "El turno solicitado ya no está disponible.",
                List.of(),
                suggestedSlot);
    }
}
