package de.remsfal.core.validation;

import de.remsfal.core.model.ticketing.TimeSlotModel;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Validator implementation for {@link ValidTimeSlots}.
 */
public class ValidTimeSlotsValidator implements ConstraintValidator<ValidTimeSlots, List<? extends TimeSlotModel>> {

    private int min;
    private int max;
    private Duration maxDuration;

    @Override
    public void initialize(final ValidTimeSlots annotation) {
        this.min = annotation.min();
        this.max = annotation.max();
        this.maxDuration = Duration.ofHours(annotation.maxDurationHours());
    }

    @Override
    public boolean isValid(final List<? extends TimeSlotModel> slots, final ConstraintValidatorContext context) {
        if (slots == null) {
            return true;
        }
        if (slots.size() < min || slots.size() > max) {
            return fail(context, "Between " + min + " and " + max + " time slots must be proposed");
        }
        if (slots.stream().anyMatch(slot -> slot == null || slot.getStart() == null || slot.getEnd() == null)) {
            // reported by @NotNull on the slot attributes
            return true;
        }
        final Instant now = Instant.now();
        for (final TimeSlotModel slot : slots) {
            if (!slot.getStart().isBefore(slot.getEnd())) {
                return fail(context, "The start of a time slot must be before its end");
            }
            if (!slot.getStart().isAfter(now)) {
                return fail(context, "Time slots must lie in the future");
            }
            if (Duration.between(slot.getStart(), slot.getEnd()).compareTo(maxDuration) > 0) {
                return fail(context, "A time slot must not last longer than " + maxDuration.toHours() + " hours");
            }
        }
        final List<? extends TimeSlotModel> sorted = slots.stream()
            .filter(Objects::nonNull)
            .sorted(Comparator.comparing(TimeSlotModel::getStart))
            .toList();
        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i).getStart().isBefore(sorted.get(i - 1).getEnd())) {
                return fail(context, "Time slots must not overlap");
            }
        }
        return true;
    }

    private static boolean fail(final ConstraintValidatorContext context, final String message) {
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(message).addConstraintViolation();
        return false;
    }

}
