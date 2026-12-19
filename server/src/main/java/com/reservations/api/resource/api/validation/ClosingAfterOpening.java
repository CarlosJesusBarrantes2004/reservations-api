package com.reservations.api.resource.api.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ClosingAfterOpeningValidator.class)
public @interface ClosingAfterOpening {

    String message() default "La hora de cierre debe ser posterior a la hora de apertura.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
