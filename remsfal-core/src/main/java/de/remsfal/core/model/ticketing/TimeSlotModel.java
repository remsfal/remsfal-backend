package de.remsfal.core.model.ticketing;

import java.time.Instant;
import java.util.UUID;

/**
 * A time window proposed by a contractor for an appointment with a tenant.
 */
public interface TimeSlotModel {

    UUID getSlotId();

    Instant getStart();

    Instant getEnd();

}
