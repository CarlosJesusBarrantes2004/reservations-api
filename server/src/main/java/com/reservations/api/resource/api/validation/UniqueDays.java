package com.reservations.api.resource.api.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = UniqueDaysValidator.class)
public @interface UniqueDays {

    String message() default "No se puede repetir un día en el horario.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
