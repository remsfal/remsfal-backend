package de.remsfal.common.calendar;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import jakarta.ws.rs.core.MediaType;

import de.remsfal.core.model.ticketing.AppointmentModel;
import de.remsfal.core.model.ticketing.TimeSlotModel;

import net.fortuna.ical4j.data.CalendarOutputter;
import net.fortuna.ical4j.model.Calendar;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.property.Description;
import net.fortuna.ical4j.model.property.DtEnd;
import net.fortuna.ical4j.model.property.DtStamp;
import net.fortuna.ical4j.model.property.DtStart;
import net.fortuna.ical4j.model.property.Location;
import net.fortuna.ical4j.model.property.ProdId;
import net.fortuna.ical4j.model.property.Sequence;
import net.fortuna.ical4j.model.property.Summary;
import net.fortuna.ical4j.model.property.Uid;
import net.fortuna.ical4j.model.property.Url;
import net.fortuna.ical4j.model.property.immutable.ImmutableCalScale;
import net.fortuna.ical4j.model.property.immutable.ImmutableMethod;
import net.fortuna.ical4j.model.property.immutable.ImmutableStatus;
import net.fortuna.ical4j.model.property.immutable.ImmutableVersion;
import net.fortuna.ical4j.validate.ValidationException;

/**
 * Generates iCalendar (RFC 5545) files for appointments coordinated between a contractor and a tenant.
 * The calendar UID is derived from the appointment ID and the SEQUENCE from the appointment revision, so
 * calendar clients update an existing entry on rescheduling or cancellation instead of creating a new one.
 */
public final class AppointmentCalendar {

    public static final MediaType MEDIA_TYPE = MediaType.valueOf("text/calendar");

    static final String PRODUCT_ID = "-//REMSFAL//Appointment//DE";
    static final String UID_DOMAIN = "@remsfal.de";

    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        .withZone(ZoneOffset.UTC);

    private AppointmentCalendar() {
        // Utility class
    }

    /**
     * Details of the calendar event that are not part of the appointment payload.
     *
     * @param summary     title of the event, e.g. the issue title
     * @param description free text description, may be {@code null}
     * @param location    place of performance, may be {@code null}
     * @param url         link to the issue, may be {@code null}
     * @param timestamp   time the appointment state was recorded (DTSTAMP)
     */
    public record EventDetails(String summary, String description, String location, String url,
        Instant timestamp) {
    }

    /**
     * Creates the calendar file for a scheduled appointment.
     */
    public static byte[] scheduled(final AppointmentModel appointment, final EventDetails details) {
        return generate(appointment, details, false);
    }

    /**
     * Creates the calendar file for a cancelled appointment.
     */
    public static byte[] cancelled(final AppointmentModel appointment, final EventDetails details) {
        return generate(appointment, details, true);
    }

    /**
     * Returns the file name of the calendar file, e.g. {@code termin-2026-12-03.ics}.
     */
    public static String fileName(final AppointmentModel appointment) {
        final TimeSlotModel slot = selectedSlot(appointment);
        final boolean cancelled = appointment.getStatus() == AppointmentModel.AppointmentStatus.CANCELLED;
        return (cancelled ? "termin-abgesagt-" : "termin-") + FILE_DATE.format(slot.getStart()) + ".ics";
    }

    public static String uid(final AppointmentModel appointment) {
        return appointment.getAppointmentId() + UID_DOMAIN;
    }

    private static byte[] generate(final AppointmentModel appointment, final EventDetails details,
        final boolean cancelled) {
        if (appointment.getAppointmentId() == null) {
            throw new IllegalArgumentException("Appointment ID is required to generate a calendar file");
        }
        final TimeSlotModel slot = selectedSlot(appointment);

        final VEvent event = new VEvent(false);
        event.add(new Uid(uid(appointment)));
        event.add(new Sequence(appointment.getSequence() != null ? appointment.getSequence() : 0));
        event.add(new DtStamp(details.timestamp() != null ? details.timestamp() : Instant.now()));
        event.add(new DtStart<>(slot.getStart()));
        event.add(new DtEnd<>(slot.getEnd()));
        event.add(new Summary(details.summary() != null ? details.summary() : "Termin"));
        if (details.description() != null && !details.description().isBlank()) {
            event.add(new Description(details.description()));
        }
        if (details.location() != null && !details.location().isBlank()) {
            event.add(new Location(details.location()));
        }
        if (details.url() != null && !details.url().isBlank()) {
            try {
                event.add(new Url(java.net.URI.create(details.url())));
            } catch (IllegalArgumentException e) {
                // ignore malformed links, the URL is optional
            }
        }
        event.add(cancelled ? ImmutableStatus.VEVENT_CANCELLED : ImmutableStatus.VEVENT_CONFIRMED);

        final Calendar calendar = new Calendar();
        calendar.add(new ProdId(PRODUCT_ID));
        calendar.add(ImmutableVersion.VERSION_2_0);
        calendar.add(ImmutableCalScale.GREGORIAN);
        calendar.add(cancelled ? ImmutableMethod.CANCEL : ImmutableMethod.PUBLISH);
        calendar.add(event);

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            new CalendarOutputter(false).output(calendar, out);
            return out.toByteArray();
        } catch (IOException | ValidationException e) {
            throw new IllegalStateException("Failed to generate calendar file", e);
        }
    }

    private static TimeSlotModel selectedSlot(final AppointmentModel appointment) {
        return appointment.getSelectedSlot()
            .orElseThrow(() -> new IllegalArgumentException("Appointment has no selected time slot"));
    }

}
