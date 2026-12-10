package de.remsfal.notification.boundary.eventing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import de.remsfal.core.json.ImmutableAddressJson;
import de.remsfal.core.json.ImmutableContractorJson;
import de.remsfal.core.json.eventing.ImmutableIssueEventJson;
import de.remsfal.core.json.eventing.IssueEventJson.IssueEventType;
import de.remsfal.core.json.project.ImmutableRentalAgreementJson;
import de.remsfal.core.json.project.ImmutableTenantJson;
import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableAppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableIssueJson;
import de.remsfal.core.json.ticketing.ImmutableTimeSlotJson;
import de.remsfal.core.model.ticketing.AppointmentModel.AppointmentStatus;
import de.remsfal.test.kafka.AbstractKafkaTest;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.vertx.ext.mail.MailMessage;
import jakarta.inject.Inject;

@QuarkusTest
@QuarkusTestResource(KafkaCompanionResource.class)
class AppointmentEmailTest extends AbstractKafkaTest {

    static final String TENANT_EMAIL = "tenant-appointment@example.com";
    static final String CONTRACTOR_EMAIL = "contractor-appointment@example.com";

    @Inject
    IssueEventConsumer consumer;

    @Inject
    MockMailbox mailbox;

    final UUID proposalId = UUID.randomUUID();
    final UUID appointmentId = UUID.randomUUID();
    final UUID firstSlotId = UUID.randomUUID();
    final UUID secondSlotId = UUID.randomUUID();
    final Instant start = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);

    @Override
    @BeforeEach
    protected void clearAllTopics() {
        mailbox.clear();
    }

    private AppointmentJson appointment(final AppointmentStatus status, final String reason, final int sequence) {
        final boolean scheduledOrCancelled = status == AppointmentStatus.SCHEDULED
            || status == AppointmentStatus.CANCELLED;
        return ImmutableAppointmentJson.builder()
            .proposalId(proposalId)
            .appointmentId(scheduledOrCancelled ? appointmentId : null)
            .status(status)
            .addTimeSlots(ImmutableTimeSlotJson.builder().slotId(firstSlotId)
                .start(start).end(start.plus(2, ChronoUnit.HOURS)).build())
            .addTimeSlots(ImmutableTimeSlotJson.builder().slotId(secondSlotId)
                .start(start.plus(1, ChronoUnit.DAYS)).end(start.plus(1, ChronoUnit.DAYS).plus(2, ChronoUnit.HOURS))
                .build())
            .selectedSlotId(scheduledOrCancelled ? secondSlotId : null)
            .reason(reason)
            .sequence(scheduledOrCancelled ? sequence : null)
            .build();
    }

    private void consume(final IssueEventType type, final AppointmentJson appointment) {
        final UUID issueId = UUID.randomUUID();
        final ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(type)
            .issueId(issueId)
            .issue(ImmutableIssueJson.builder().id(issueId).projectId(UUID.randomUUID()).title("Heizung defekt")
                .build())
            .rentalAgreement(ImmutableRentalAgreementJson.builder()
                .id(UUID.randomUUID())
                .addTenants(ImmutableTenantJson.builder().firstName("Max").lastName("Mieter").email(TENANT_EMAIL)
                    .build())
                .addTenants(ImmutableTenantJson.builder().firstName("Ohne").lastName("Mail").build())
                .build())
            .contractor(ImmutableContractorJson.builder().id(UUID.randomUUID()).name("Bauservice GmbH")
                .email(CONTRACTOR_EMAIL).build())
            .placeOfPerformance(ImmutableAddressJson.builder().street("Hauptstr. 1").zip("10115").city("Berlin")
                .build())
            .appointment(appointment)
            .build();
        consumer.consumeIssueEvent(Message.of(event)).toCompletableFuture().join();
    }

    private static String attachment(final MailMessage message) {
        assertEquals(1, message.getAttachment().size());
        assertEquals("text/calendar", message.getAttachment().get(0).getContentType());
        return message.getAttachment().get(0).getData().toString();
    }

    @Test
    void appointmentRequested_sendsProposalsToTenantOnly() {
        consume(IssueEventType.APPOINTMENT_REQUESTED, appointment(AppointmentStatus.PROPOSED, null, 0));

        final List<MailMessage> sent = mailbox.getMailMessagesSentTo(TENANT_EMAIL);
        assertEquals(1, sent.size());
        assertEquals(1, mailbox.getTotalMessagesSent());
        final MailMessage message = sent.get(0);
        assertEquals("Terminvorschläge zu Ihrem Anliegen: Heizung defekt", message.getSubject());
        assertTrue(message.getHtml().contains("Max Mieter"));
        assertTrue(message.getHtml().contains("Hauptstr. 1, 10115 Berlin"));
        assertTrue(message.getAttachment() == null || message.getAttachment().isEmpty());
    }

    @Test
    void appointmentScheduled_sendsCalendarToTenantAndContractor() {
        consume(IssueEventType.APPOINTMENT_SCHEDULED, appointment(AppointmentStatus.SCHEDULED, null, 0));

        assertEquals(2, mailbox.getTotalMessagesSent());
        final String tenantIcs = attachment(mailbox.getMailMessagesSentTo(TENANT_EMAIL).get(0));
        assertTrue(tenantIcs.contains("UID:" + appointmentId + "@remsfal.de"));
        assertTrue(tenantIcs.contains("METHOD:PUBLISH"));
        assertTrue(tenantIcs.contains("LOCATION:Hauptstr. 1\\, 10115 Berlin"));
        final String contractorIcs = attachment(mailbox.getMailMessagesSentTo(CONTRACTOR_EMAIL).get(0));
        assertTrue(contractorIcs.contains("STATUS:CONFIRMED"));
    }

    @Test
    void appointmentRejected_sendsReasonToContractorOnly() {
        consume(IssueEventType.APPOINTMENT_REJECTED, appointment(AppointmentStatus.REJECTED, "Ich bin verreist", 0));

        assertEquals(1, mailbox.getTotalMessagesSent());
        final MailMessage message = mailbox.getMailMessagesSentTo(CONTRACTOR_EMAIL).get(0);
        assertTrue(message.getHtml().contains("Ich bin verreist"));
    }

    @Test
    void appointmentCancelled_sendsCancellationCalendarToTenant() {
        consume(IssueEventType.APPOINTMENT_CANCELLED, appointment(AppointmentStatus.CANCELLED, "Krankheit", 1));

        assertEquals(1, mailbox.getTotalMessagesSent());
        final MailMessage message = mailbox.getMailMessagesSentTo(TENANT_EMAIL).get(0);
        assertTrue(message.getHtml().contains("Krankheit"));
        final String ics = attachment(message);
        assertTrue(ics.contains("METHOD:CANCEL"));
        assertTrue(ics.contains("SEQUENCE:1"));
    }

    @Test
    void appointmentWithdrawn_informsTenantWithoutCalendar() {
        consume(IssueEventType.APPOINTMENT_WITHDRAWN, appointment(AppointmentStatus.WITHDRAWN, null, 0));

        assertEquals(1, mailbox.getTotalMessagesSent());
        final MailMessage message = mailbox.getMailMessagesSentTo(TENANT_EMAIL).get(0);
        assertEquals("Terminvorschläge zurückgezogen: Heizung defekt", message.getSubject());
        assertTrue(message.getAttachment() == null || message.getAttachment().isEmpty());
    }

}
