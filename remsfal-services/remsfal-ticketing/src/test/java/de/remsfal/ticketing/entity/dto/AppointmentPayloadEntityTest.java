package de.remsfal.ticketing.entity.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableAppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableTimeSlotJson;
import de.remsfal.core.model.ticketing.AppointmentModel.AppointmentStatus;
import de.remsfal.core.model.ticketing.IssueRequestModel.IssueRequestType;

class AppointmentPayloadEntityTest {

    private final UUID slotId = UUID.randomUUID();

    private AppointmentJson appointment() {
        return ImmutableAppointmentJson.builder()
            .appointmentId(UUID.randomUUID())
            .status(AppointmentStatus.SCHEDULED)
            .addTimeSlots(ImmutableTimeSlotJson.builder().slotId(slotId)
                .start(Instant.parse("2026-12-03T07:00:00Z")).end(Instant.parse("2026-12-03T09:00:00Z")).build())
            .selectedSlotId(slotId)
            .reason("Grund")
            .sequence(1)
            .build();
    }

    @Test
    void roundTrip_preservesAllFieldsAsReadableJson() {
        final AppointmentJson appointment = appointment();
        final String json = AbstractEntity.writeAppointmentPayload(appointment);

        assertTrue(json.contains("\"start\":\"2026-12-03T07:00:00Z\""));
        assertFalse(json.contains("\"selectedSlot\""));
        assertEquals(appointment, AbstractEntity.readAppointmentPayload(json));
    }

    @Test
    void nullAndBlank_mapToNull() {
        assertNull(AbstractEntity.writeAppointmentPayload(null));
        assertNull(AbstractEntity.readAppointmentPayload(null));
        assertNull(AbstractEntity.readAppointmentPayload(" "));
    }

    @Test
    void read_acceptsOffsetTimestamps() {
        final AppointmentJson appointment = AbstractEntity.readAppointmentPayload("{\"timeSlots\":[{\"start\":"
            + "\"2026-12-03T08:00:00+01:00\",\"end\":\"2026-12-03T10:00:00+01:00\"}]}");
        assertEquals(Instant.parse("2026-12-03T07:00:00Z"), appointment.getTimeSlots().get(0).getStart());
    }

    @Test
    void read_invalidJson_throws() {
        assertThrows(IllegalStateException.class, () -> AbstractEntity.readAppointmentPayload("{invalid"));
    }

    @Test
    void entities_exposeTypedPayload() {
        final IssueRequestEntity request = new IssueRequestEntity();
        assertEquals(IssueRequestType.MESSAGE, request.getType());
        request.setType(IssueRequestType.APPOINTMENT);
        request.setAppointment(appointment());
        assertEquals("APPOINTMENT", request.getRequestType());
        assertEquals(appointment().getSelectedSlotId(), request.getAppointment().getSelectedSlotId());

        final AppointmentJson appointment = appointment();
        final TenantTimelineEntity entry = new TenantTimelineEntity();
        entry.setAppointment(appointment);
        assertEquals(AbstractEntity.writeAppointmentPayload(appointment), entry.getPayloadJson());
        assertEquals(appointment, entry.getAppointment());
    }

}
