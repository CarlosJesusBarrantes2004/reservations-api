package com.reservations.api.resource.api.validation;

import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class ClosingAfterOpeningValidator implements ConstraintValidator<ClosingAfterOpening, ScheduleWindowRequest> {

    @Override
    public boolean isValid(ScheduleWindowRequest value, ConstraintValidatorContext context) {
        if (value == null || value.openingTime() == null || value.closingTime() == null) {
            return true;
        }
        return value.closingTime().isAfter(value.openingTime());
    }
}
