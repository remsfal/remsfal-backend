package de.remsfal.core.model.ticketing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Structured payload of an appointment coordination between a contractor and a tenant. The same structure is
 * stored with an open appointment request and with every timeline entry documenting the coordination.
 * <p>
 * A proposal ({@link AppointmentStatus#PROPOSED}, {@link AppointmentStatus#REJECTED},
 * {@link AppointmentStatus#WITHDRAWN}) is identified by its {@link #getProposalId() proposal ID} and has no
 * appointment ID yet. The {@link #getAppointmentId() appointment ID} and {@link #getSequence() sequence} are
 * assigned once a time slot is accepted ({@link AppointmentStatus#SCHEDULED}) and stay stable across rescheduling
 * and cancellation, so only {@code SCHEDULED} and {@code CANCELLED} change the state of an appointment.
 */
public interface AppointmentModel {

    enum AppointmentStatus {
        PROPOSED,
        SCHEDULED,
        REJECTED,
        WITHDRAWN,
        CANCELLED
    }

    UUID getProposalId();

    UUID getAppointmentId();

    AppointmentStatus getStatus();

    List<? extends TimeSlotModel> getTimeSlots();

    UUID getSelectedSlotId();

    String getReason();

    UUID getReplacesAppointmentId();

    Integer getSequence();

    default Optional<TimeSlotModel> findTimeSlot(final UUID slotId) {
        if (slotId == null || getTimeSlots() == null) {
            return Optional.empty();
        }
        return getTimeSlots().stream()
            .filter(slot -> slotId.equals(slot.getSlotId()))
            .map(TimeSlotModel.class::cast)
            .findFirst();
    }

    default Optional<TimeSlotModel> getSelectedSlot() {
        return findTimeSlot(getSelectedSlotId());
    }

}
