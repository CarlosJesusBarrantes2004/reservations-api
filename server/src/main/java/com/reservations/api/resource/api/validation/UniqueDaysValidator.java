package com.reservations.api.resource.api.validation;

import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ScheduleWindowRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.Set;

public class UniqueDaysValidator implements ConstraintValidator<UniqueDays, CreateResourceRequest> {

    @Override
    public boolean isValid(CreateResourceRequest value, ConstraintValidatorContext context) {
        if (value == null || value.schedule() == null || value.schedule().isEmpty()) {
            return true;
        }
        Set<DayOfWeek> seenDays = EnumSet.noneOf(DayOfWeek.class);
        for (ScheduleWindowRequest window : value.schedule()) {
            if (window == null || window.dayOfWeek() == null) {
                continue;
            }
            if (!seenDays.add(window.dayOfWeek())) {
                return false;
            }
        }
        return true;
    }
}
