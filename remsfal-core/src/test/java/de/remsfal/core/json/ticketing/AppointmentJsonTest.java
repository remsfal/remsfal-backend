package de.remsfal.core.json.ticketing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import de.remsfal.core.model.ticketing.AppointmentModel;
import de.remsfal.core.model.ticketing.TimeSlotModel;

class AppointmentJsonTest {

    private final UUID slotId = UUID.randomUUID();

    private AppointmentJson appointment() {
        return ImmutableAppointmentJson.builder()
            .proposalId(UUID.randomUUID())
            .appointmentId(UUID.randomUUID())
            .status(AppointmentModel.AppointmentStatus.SCHEDULED)
            .addTimeSlots(ImmutableTimeSlotJson.builder().slotId(slotId)
                .start(Instant.parse("2026-12-03T07:00:00Z")).end(Instant.parse("2026-12-03T09:00:00Z")).build())
            .selectedSlotId(slotId)
            .sequence(0)
            .build();
    }

    @Test
    void selectedSlot_resolvesSlotById() {
        assertEquals(slotId, appointment().getSelectedSlot().orElseThrow().getSlotId());
        assertTrue(appointment().findTimeSlot(UUID.randomUUID()).isEmpty());
        assertTrue(appointment().findTimeSlot(null).isEmpty());
    }

    @Test
    void valueOf_returnsSameInstanceForJsonAndNullForNull() {
        final AppointmentJson appointment = appointment();
        assertSame(appointment, AppointmentJson.valueOf(appointment));
        assertNull(AppointmentJson.valueOf(null));
    }

    @Test
    void valueOf_copiesForeignModel() {
        final AppointmentJson source = appointment();
        final AppointmentModel model = new AppointmentModel() {
            @Override public UUID getProposalId() { return source.getProposalId(); }
            @Override public UUID getAppointmentId() { return source.getAppointmentId(); }
            @Override public AppointmentStatus getStatus() { return source.getStatus(); }
            @Override public List<? extends TimeSlotModel> getTimeSlots() { return source.getTimeSlots(); }
            @Override public UUID getSelectedSlotId() { return source.getSelectedSlotId(); }
            @Override public String getReason() { return null; }
            @Override public UUID getReplacesAppointmentId() { return null; }
            @Override public Integer getSequence() { return source.getSequence(); }
        };
        assertEquals(source, AppointmentJson.valueOf(model));
        assertEquals(Optional.of(slotId), model.getSelectedSlot().map(TimeSlotModel::getSlotId));
    }

}
