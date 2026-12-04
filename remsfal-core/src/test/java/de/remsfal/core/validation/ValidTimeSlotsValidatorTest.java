package de.remsfal.core.validation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;

import de.remsfal.core.json.ticketing.ImmutableTimeSlotJson;
import de.remsfal.core.json.ticketing.TimeSlotJson;
import jakarta.validation.ConstraintValidatorContext;

class ValidTimeSlotsValidatorTest {

    private final ValidTimeSlotsValidator validator = new ValidTimeSlotsValidator();
    private final Instant base = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
    private ConstraintValidatorContext context;

    @BeforeEach
    void setUp() {
        final ValidTimeSlots annotation = mock(ValidTimeSlots.class);
        when(annotation.min()).thenReturn(2);
        when(annotation.max()).thenReturn(5);
        when(annotation.maxDurationHours()).thenReturn(12);
        validator.initialize(annotation);
        context = mock(ConstraintValidatorContext.class, Answers.RETURNS_DEEP_STUBS);
    }

    private static TimeSlotJson slot(final Instant start, final long hours) {
        return ImmutableTimeSlotJson.builder().start(start).end(start.plus(hours, ChronoUnit.HOURS)).build();
    }

    private TimeSlotJson day(final int day) {
        return slot(base.plus(day, ChronoUnit.DAYS), 2);
    }

    @Test
    void nullList_isValid() {
        assertTrue(validator.isValid(null, context));
    }

    @Test
    void twoToFiveSlots_areValid() {
        assertTrue(validator.isValid(List.of(day(0), day(1)), context));
        assertTrue(validator.isValid(List.of(day(0), day(1), day(2), day(3), day(4)), context));
    }

    @Test
    void tooFewOrTooManySlots_areInvalid() {
        assertFalse(validator.isValid(List.of(day(0)), context));
        assertFalse(validator.isValid(List.of(day(0), day(1), day(2), day(3), day(4), day(5)), context));
        verify(context.buildConstraintViolationWithTemplate(anyString()), org.mockito.Mockito.atLeastOnce())
            .addConstraintViolation();
    }

    @Test
    void endBeforeStart_isInvalid() {
        final TimeSlotJson reversed = ImmutableTimeSlotJson.builder().start(base).end(base.minusSeconds(60)).build();
        assertFalse(validator.isValid(List.of(reversed, day(1)), context));
    }

    @Test
    void slotInPast_isInvalid() {
        assertFalse(validator.isValid(List.of(slot(Instant.now().minus(1, ChronoUnit.DAYS), 2), day(1)), context));
    }

    @Test
    void tooLongSlot_isInvalid() {
        assertFalse(validator.isValid(List.of(slot(base, 13), day(1)), context));
    }

    @Test
    void overlappingSlots_areInvalid() {
        assertFalse(validator.isValid(List.of(slot(base, 2), slot(base.plus(1, ChronoUnit.HOURS), 2)), context));
    }

    @Test
    void adjacentSlots_areValid() {
        assertTrue(validator.isValid(List.of(slot(base, 2), slot(base.plus(2, ChronoUnit.HOURS), 2)), context));
    }

}
