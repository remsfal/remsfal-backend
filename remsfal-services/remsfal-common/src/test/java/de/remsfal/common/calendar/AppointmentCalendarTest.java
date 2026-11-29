package de.remsfal.common.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableAppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableTimeSlotJson;
import de.remsfal.core.model.ticketing.AppointmentModel.AppointmentStatus;
import net.fortuna.ical4j.data.CalendarBuilder;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.component.VEvent;

class AppointmentCalendarTest {

    private final UUID appointmentId = UUID.randomUUID();
    private final UUID slotId = UUID.randomUUID();
    private final AppointmentCalendar.EventDetails details = new AppointmentCalendar.EventDetails(
        "Termin: Heizung defekt", "Bitte Zugang zum Keller", "Hauptstr. 1, 10115 Berlin", "https://remsfal.de",
        Instant.parse("2026-11-29T10:00:00Z"));

    private AppointmentJson appointment(final AppointmentStatus status, final int sequence) {
        return ImmutableAppointmentJson.builder()
            .appointmentId(appointmentId)
            .status(status)
            .addTimeSlots(ImmutableTimeSlotJson.builder().slotId(UUID.randomUUID())
                .start(Instant.parse("2026-12-02T07:00:00Z")).end(Instant.parse("2026-12-02T09:00:00Z")).build())
            .addTimeSlots(ImmutableTimeSlotJson.builder().slotId(slotId)
                .start(Instant.parse("2026-12-03T07:00:00Z")).end(Instant.parse("2026-12-03T09:00:00Z")).build())
            .selectedSlotId(slotId)
            .sequence(sequence)
            .build();
    }

    private static Calendar parse(final byte[] ics) throws Exception {
        return new CalendarBuilder().build(new ByteArrayInputStream(ics));
    }

    @Test
    void scheduled_containsSelectedSlotAsConfirmedEvent() throws Exception {
        final byte[] ics = AppointmentCalendar.scheduled(appointment(AppointmentStatus.SCHEDULED, 0), details);
        final String text = new String(ics, StandardCharsets.UTF_8);

        assertTrue(text.contains("METHOD:PUBLISH"));
        assertTrue(text.contains("PRODID:-//REMSFAL//Appointment//DE"));
        assertTrue(text.contains("DTSTART:20261203T070000Z"));
        assertTrue(text.contains("DTEND:20261203T090000Z"));
        assertTrue(text.contains("DTSTAMP:20261129T100000Z"));

        final VEvent event = parse(ics).getComponent(VEvent.VEVENT).map(VEvent.class::cast).orElseThrow();
        assertEquals(appointmentId + "@remsfal.de", event.getUid().orElseThrow().getValue());
        assertEquals("0", event.getSequence().getValue());
        assertEquals("CONFIRMED", event.getStatus().getValue());
        assertEquals("Termin: Heizung defekt", event.getSummary().getValue());
        assertEquals("Hauptstr. 1, 10115 Berlin", event.getLocation().getValue());
    }

    @Test
    void cancelled_containsCancelMethodAndSequence() throws Exception {
        final byte[] ics = AppointmentCalendar.cancelled(appointment(AppointmentStatus.CANCELLED, 2), details);
        final String text = new String(ics, StandardCharsets.UTF_8);

        assertTrue(text.contains("METHOD:CANCEL"));
        assertTrue(text.contains("STATUS:CANCELLED"));
        assertTrue(text.contains("SEQUENCE:2"));
        assertTrue(text.contains("UID:" + appointmentId + "@remsfal.de"));
    }

    @Test
    void fileName_containsDateOfSelectedSlot() {
        assertEquals("termin-2026-12-03.ics",
            AppointmentCalendar.fileName(appointment(AppointmentStatus.SCHEDULED, 0)));
        assertEquals("termin-abgesagt-2026-12-03.ics",
            AppointmentCalendar.fileName(appointment(AppointmentStatus.CANCELLED, 1)));
    }

    @Test
    void withoutSelectedSlot_throws() {
        final AppointmentJson proposal = ImmutableAppointmentJson.copyOf(appointment(AppointmentStatus.PROPOSED, 0))
            .withSelectedSlotId(null);
        assertThrows(IllegalArgumentException.class, () -> AppointmentCalendar.scheduled(proposal, details));
    }

}
