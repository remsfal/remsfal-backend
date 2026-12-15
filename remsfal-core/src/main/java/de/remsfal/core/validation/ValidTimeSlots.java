package de.remsfal.core.validation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * Validates a list of proposed appointment time slots: between {@link #min()} and {@link #max()} slots, each slot
 * starts before it ends, lies in the future, lasts at most {@link #maxDurationHours()} hours, and no two slots
 * overlap.
 */
@Target({ ElementType.METHOD, ElementType.FIELD, ElementType.PARAMETER })
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidTimeSlotsValidator.class)
@Documented
public @interface ValidTimeSlots {

    String message() default "Invalid time slots";

    int min() default 2;

    int max() default 5;

    int maxDurationHours() default 12;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
