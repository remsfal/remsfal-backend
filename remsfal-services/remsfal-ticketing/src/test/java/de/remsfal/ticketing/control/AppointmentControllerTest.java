package de.remsfal.ticketing.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.datastax.oss.quarkus.test.CassandraTestResource;

import de.remsfal.core.json.eventing.IssueEventJson.IssueEventType;
import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableAppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableIssueRequestJson;
import de.remsfal.core.json.ticketing.ImmutableIssueRequestResponseJson;
import de.remsfal.core.json.ticketing.ImmutableTimeSlotJson;
import de.remsfal.core.model.UserContext;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.model.ticketing.AppointmentModel.AppointmentStatus;
import de.remsfal.core.model.ticketing.IssueRequestModel.IssueRequestType;
import de.remsfal.core.model.ticketing.MessagePurpose;
import de.remsfal.ticketing.AbstractTicketingTest;
import de.remsfal.ticketing.TicketingTestData;
import de.remsfal.ticketing.boundary.eventing.IssueEventProducer;
import de.remsfal.ticketing.entity.dao.IssueRepository;
import de.remsfal.ticketing.entity.dao.IssueRequestRepository;
import de.remsfal.ticketing.entity.dto.ContractorTimelineEntity;
import de.remsfal.ticketing.entity.dto.IssueAttachmentEntity;
import de.remsfal.ticketing.entity.dto.IssueEntity;
import de.remsfal.ticketing.entity.dto.IssueKey;
import de.remsfal.ticketing.entity.dto.IssueRequestEntity;
import de.remsfal.ticketing.entity.dto.TenantTimelineEntity;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.mockito.InjectSpy;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;

@QuarkusTest
@QuarkusTestResource(CassandraTestResource.class)
class AppointmentControllerTest extends AbstractTicketingTest {

    private static final UserModel CONTRACTOR_USER = TicketingTestData.userModel(UUID.randomUUID(), "Contractor");
    private static final UserModel TENANT_USER = TicketingTestData.userModel(UUID.randomUUID(), "Tenant");

    @Inject
    IssueRequestController issueRequestController;

    @Inject
    AppointmentController appointmentController;

    @Inject
    IssueRequestRepository issueRequestRepository;

    @Inject
    IssueRepository issueRepository;

    @Inject
    ContractorTimelineController contractorTimelineController;

    @Inject
    TenantTimelineController tenantTimelineController;

    @Inject
    AttachmentController attachmentController;

    @InjectSpy
    IssueEventProducer issueEventProducer;

    private final UUID agreementId = UUID.randomUUID();
    private final UUID organizationId = UUID.randomUUID();

    private IssueEntity createIssue() {
        final IssueKey key = new IssueKey();
        key.setProjectId(UUID.randomUUID());
        key.setIssueId(UUID.randomUUID());
        final IssueEntity issue = new IssueEntity();
        issue.setKey(key);
        issue.setTitle("Heizung defekt");
        issue.setAgreementId(agreementId);
        issue.isVisibleToTenants(true);
        return issueRepository.insert(issue);
    }

    private static AppointmentJson proposal(final UUID replacesAppointmentId) {
        final Instant base = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        return ImmutableAppointmentJson.builder()
            .addTimeSlots(ImmutableTimeSlotJson.builder().start(base).end(base.plus(2, ChronoUnit.HOURS)).build())
            .addTimeSlots(ImmutableTimeSlotJson.builder()
                .start(base.plus(1, ChronoUnit.DAYS)).end(base.plus(1, ChronoUnit.DAYS).plus(2, ChronoUnit.HOURS))
                .build())
            .replacesAppointmentId(replacesAppointmentId)
            .build();
    }

    private IssueRequestEntity requestAppointment(final IssueEntity issue, final UUID replacesAppointmentId) {
        return issueRequestController.createRequest(issue.getId(), organizationId, CONTRACTOR_USER,
            ImmutableIssueRequestJson.builder()
                .type(IssueRequestType.APPOINTMENT)
                .message("Wann passt es Ihnen?")
                .appointment(proposal(replacesAppointmentId))
                .build(), null);
    }

    /**
     * Accepts the given time slot and returns the ID of the resulting appointment.
     */
    private UUID accept(final IssueEntity issue, final IssueRequestEntity request, final int slot) {
        final UUID slotId = request.getAppointment().getTimeSlots().get(slot).getSlotId();
        issueRequestController.answerRequest(issue.getId(), request.getIssueRequestId(), TENANT_USER,
            ImmutableIssueRequestResponseJson.builder().selectedSlotId(slotId).build(), null);
        final List<TenantTimelineEntity> timeline = tenantTimeline(issue);
        return timeline.get(timeline.size() - 1).getAppointment().getAppointmentId();
    }

    private List<TenantTimelineEntity> tenantTimeline(final IssueEntity issue) {
        return tenantTimelineController.getTimelineEntries(agreementId, issue.getId(), issue.getProjectId());
    }

    private List<ContractorTimelineEntity> contractorTimeline(final IssueEntity issue) {
        return contractorTimelineController.getTimelineEntries(issue.getId(), organizationId);
    }

    private String readCalendar(final IssueEntity issue, final UUID attachmentId) throws Exception {
        final IssueAttachmentEntity attachment = attachmentController.getAttachment(issue.getId(), attachmentId);
        assertEquals("text/calendar", attachment.getContentType());
        try (InputStream in = attachmentController.downloadAttachment(attachment.getObjectName())) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void createRequest_storesProposalWithSlotIdsInRequestAndBothTimelines() {
        final IssueEntity issue = createIssue();

        final IssueRequestEntity request = requestAppointment(issue, null);

        final IssueRequestEntity persisted = issueRequestRepository
            .findByIssueAndRequestId(issue.getId(), request.getIssueRequestId()).orElseThrow();
        assertEquals(IssueRequestType.APPOINTMENT, persisted.getType());
        assertEquals("Wann passt es Ihnen?", persisted.getMessage());
        final AppointmentJson appointment = persisted.getAppointment();
        assertEquals(request.getIssueRequestId(), appointment.getProposalId());
        assertNull(appointment.getAppointmentId());
        assertNull(appointment.getSequence());
        assertEquals(AppointmentStatus.PROPOSED, appointment.getStatus());
        assertEquals(2, appointment.getTimeSlots().size());
        appointment.getTimeSlots().forEach(slot -> assertNotNull(slot.getSlotId()));

        final TenantTimelineEntity tenantEntry = tenantTimeline(issue).get(0);
        assertEquals(MessagePurpose.APPOINTMENT_REQUESTED, tenantEntry.getPurpose());
        assertEquals(appointment, tenantEntry.getAppointment());
        final ContractorTimelineEntity contractorEntry = contractorTimeline(issue).get(0);
        assertEquals(MessagePurpose.APPOINTMENT_REQUESTED, contractorEntry.getPurpose());
        assertEquals(appointment, contractorEntry.getAppointment());

        verify(issueEventProducer).sendAppointmentEvent(eq(IssueEventType.APPOINTMENT_REQUESTED), any(),
            eq(appointment), isNull(), eq(organizationId), eq(CONTRACTOR_USER));
    }

    @Test
    void createRequest_secondOpenAppointmentRequest_throwsConflict() {
        final IssueEntity issue = createIssue();
        requestAppointment(issue, null);

        final ClientErrorException e = assertThrows(ClientErrorException.class,
            () -> requestAppointment(issue, null));
        assertEquals(409, e.getResponse().getStatus());
    }

    @Test
    void createRequest_appointmentOnMessageRequest_throwsBadRequest() {
        final IssueEntity issue = createIssue();
        final ImmutableIssueRequestJson request = ImmutableIssueRequestJson.builder()
            .message("Hallo")
            .appointment(proposal(null))
            .build();

        final UUID issueId = issue.getId();
        assertThrows(BadRequestException.class, () -> issueRequestController.createRequest(issueId,
            organizationId, CONTRACTOR_USER, request, null));
    }

    @Test
    void answerRequest_selectedSlot_schedulesAppointmentWithCalendarInBothTimelines() throws Exception {
        final IssueEntity issue = createIssue();
        final IssueRequestEntity request = requestAppointment(issue, null);
        final UUID slotId = request.getAppointment().getTimeSlots().get(1).getSlotId();

        final UUID appointmentId = accept(issue, request, 1);

        assertTrue(issueRequestRepository.findByIssueAndRequestId(issue.getId(), request.getIssueRequestId())
            .isEmpty());
        final TenantTimelineEntity tenantEntry = tenantTimeline(issue).get(1);
        assertEquals(MessagePurpose.APPOINTMENT_SCHEDULED, tenantEntry.getPurpose());
        assertNotNull(appointmentId);
        assertEquals(request.getIssueRequestId(), tenantEntry.getAppointment().getProposalId());
        assertEquals(0, tenantEntry.getAppointment().getSequence());
        assertEquals(UserContext.TENANT, tenantEntry.getSenderRole());
        assertEquals(AppointmentStatus.SCHEDULED, tenantEntry.getAppointment().getStatus());
        assertEquals(slotId, tenantEntry.getAppointment().getSelectedSlotId());
        assertEquals(1, tenantEntry.getAttachmentIds().size());

        final ContractorTimelineEntity contractorEntry = contractorTimeline(issue).get(1);
        assertEquals(MessagePurpose.APPOINTMENT_SCHEDULED, contractorEntry.getPurpose());
        assertEquals(tenantEntry.getAttachmentIds(), contractorEntry.getAttachmentIds());

        final String ics = readCalendar(issue, tenantEntry.getAttachmentIds().get(0));
        assertTrue(ics.contains("METHOD:PUBLISH"));
        assertTrue(ics.contains("UID:" + appointmentId + "@remsfal.de"));
        assertTrue(ics.contains("SEQUENCE:0"));
        assertTrue(ics.contains("STATUS:CONFIRMED"));
        assertTrue(ics.contains("SUMMARY:Termin: Heizung defekt"));
    }

    @Test
    void answerRequest_unknownSlot_throwsBadRequestAndKeepsRequest() {
        final IssueEntity issue = createIssue();
        final IssueRequestEntity request = requestAppointment(issue, null);
        final ImmutableIssueRequestResponseJson response = ImmutableIssueRequestResponseJson.builder()
            .selectedSlotId(UUID.randomUUID())
            .build();

        final UUID issueId = issue.getId();
        final UUID requestId = request.getIssueRequestId();
        assertThrows(BadRequestException.class, () -> issueRequestController.answerRequest(issueId,
            requestId, TENANT_USER, response, null));
        assertTrue(issueRequestRepository.findByIssueAndRequestId(issue.getId(), request.getIssueRequestId())
            .isPresent());
    }

    @Test
    void answerRequest_withoutSlotAndReason_throwsBadRequest() {
        final IssueEntity issue = createIssue();
        final IssueRequestEntity request = requestAppointment(issue, null);
        final ImmutableIssueRequestResponseJson response = ImmutableIssueRequestResponseJson.builder().build();

        final UUID issueId = issue.getId();
        final UUID requestId = request.getIssueRequestId();
        assertThrows(BadRequestException.class, () -> issueRequestController.answerRequest(issueId,
            requestId, TENANT_USER, response, null));
    }

    @Test
    void answerRequest_withReason_rejectsAppointment() {
        final IssueEntity issue = createIssue();
        final IssueRequestEntity request = requestAppointment(issue, null);

        issueRequestController.answerRequest(issue.getId(), request.getIssueRequestId(), TENANT_USER,
            ImmutableIssueRequestResponseJson.builder().message("Ich bin verreist").build(), null);

        assertTrue(issueRequestRepository.findByIssueAndRequestId(issue.getId(), request.getIssueRequestId())
            .isEmpty());
        final TenantTimelineEntity tenantEntry = tenantTimeline(issue).get(1);
        assertEquals(MessagePurpose.APPOINTMENT_REJECTED, tenantEntry.getPurpose());
        assertEquals("Ich bin verreist", tenantEntry.getMessage());
        assertEquals(AppointmentStatus.REJECTED, tenantEntry.getAppointment().getStatus());
        assertNull(tenantEntry.getAppointment().getAppointmentId());
        assertEquals("Ich bin verreist", tenantEntry.getAppointment().getReason());
        assertTrue(tenantEntry.getAttachmentIds() == null || tenantEntry.getAttachmentIds().isEmpty());
        assertEquals(MessagePurpose.APPOINTMENT_REJECTED, contractorTimeline(issue).get(1).getPurpose());
    }

    @Test
    void answerRequest_requestOfOtherAgreement_throwsForbidden() {
        final IssueEntity issue = createIssue();
        final IssueRequestEntity request = requestAppointment(issue, null);
        issue.setAgreementId(UUID.randomUUID());
        issueRepository.update(issue);
        final ImmutableIssueRequestResponseJson response = ImmutableIssueRequestResponseJson.builder()
            .message("Nein").build();

        final UUID issueId = issue.getId();
        final UUID requestId = request.getIssueRequestId();
        assertThrows(jakarta.ws.rs.ForbiddenException.class, () -> issueRequestController.answerRequest(
            issueId, requestId, TENANT_USER, response, null));
    }

    @Test
    void deleteRequest_documentsWithdrawnAppointment() {
        final IssueEntity issue = createIssue();
        final IssueRequestEntity request = requestAppointment(issue, null);

        issueRequestController.deleteRequest(issue.getId(), organizationId, request.getIssueRequestId(),
            CONTRACTOR_USER);

        final TenantTimelineEntity tenantEntry = tenantTimeline(issue).get(1);
        assertEquals(MessagePurpose.REQUEST_WITHDRAWN, tenantEntry.getPurpose());
        assertEquals(AppointmentStatus.WITHDRAWN, tenantEntry.getAppointment().getStatus());
        assertEquals(request.getIssueRequestId(), tenantEntry.getAppointment().getProposalId());
        verify(issueEventProducer).sendAppointmentEvent(eq(IssueEventType.APPOINTMENT_WITHDRAWN), any(),
            eq(tenantEntry.getAppointment()), isNull(), eq(organizationId), eq(CONTRACTOR_USER));
        // a new appointment request is possible again
        assertNotNull(requestAppointment(issue, null));
    }

    @Test
    void cancel_scheduledAppointment_documentsCancellationWithCalendar() throws Exception {
        final IssueEntity issue = createIssue();
        final IssueRequestEntity request = requestAppointment(issue, null);
        final UUID appointmentId = accept(issue, request, 0);

        appointmentController.cancel(issue.getId(), organizationId, null, appointmentId, CONTRACTOR_USER,
            "Krankheit");

        final TenantTimelineEntity tenantEntry = tenantTimeline(issue).get(2);
        assertEquals(MessagePurpose.APPOINTMENT_CANCELLED, tenantEntry.getPurpose());
        assertEquals(UserContext.CONTRACTOR, tenantEntry.getSenderRole());
        assertEquals(AppointmentStatus.CANCELLED, tenantEntry.getAppointment().getStatus());
        assertEquals("Krankheit", tenantEntry.getAppointment().getReason());
        assertEquals(1, tenantEntry.getAppointment().getSequence());

        final String ics = readCalendar(issue, tenantEntry.getAttachmentIds().get(0));
        assertTrue(ics.contains("METHOD:CANCEL"));
        assertTrue(ics.contains("STATUS:CANCELLED"));
        assertTrue(ics.contains("UID:" + appointmentId + "@remsfal.de"));
        assertTrue(ics.contains("SEQUENCE:1"));

        final UUID issueId = issue.getId();
        assertThrows(BadRequestException.class, () -> appointmentController.cancel(issueId, organizationId,
            null, appointmentId, CONTRACTOR_USER, "nochmal"));
    }

    @Test
    void cancel_unknownAppointment_throwsNotFound() {
        final IssueEntity issue = createIssue();
        final UUID unknown = UUID.randomUUID();

        final UUID issueId = issue.getId();
        assertThrows(NotFoundException.class, () -> appointmentController.cancel(issueId, organizationId,
            null, unknown, CONTRACTOR_USER, "Krankheit"));
    }

    @Test
    void reschedule_keepsUidAndIncrementsSequence() throws Exception {
        final IssueEntity issue = createIssue();
        final IssueRequestEntity first = requestAppointment(issue, null);
        final UUID appointmentId = accept(issue, first, 0);

        final IssueRequestEntity reschedule = requestAppointment(issue, appointmentId);
        // the reschedule proposal is a proposal of its own and doesn't touch the scheduled appointment
        assertEquals(reschedule.getIssueRequestId(), reschedule.getAppointment().getProposalId());
        assertNull(reschedule.getAppointment().getAppointmentId());
        assertNull(reschedule.getAppointment().getSequence());
        assertEquals(appointmentId, reschedule.getAppointment().getReplacesAppointmentId());
        assertNotEquals(first.getAppointment().getTimeSlots().get(0).getSlotId(),
            reschedule.getAppointment().getTimeSlots().get(0).getSlotId());

        assertEquals(appointmentId, accept(issue, reschedule, 1));

        final AppointmentJson state = appointmentController
            .findAppointmentState(issue.getId(), organizationId, appointmentId).orElseThrow();
        assertEquals(AppointmentStatus.SCHEDULED, state.getStatus());
        assertEquals(1, state.getSequence());
        assertEquals(reschedule.getAppointment().getTimeSlots().get(1).getSlotId(), state.getSelectedSlotId());
        final TenantTimelineEntity entry = tenantTimeline(issue).get(3);
        final String ics = readCalendar(issue, entry.getAttachmentIds().get(0));
        assertTrue(ics.contains("UID:" + appointmentId + "@remsfal.de"));
        assertTrue(ics.contains("SEQUENCE:1"));
    }

    @Test
    void reschedule_ofUnscheduledAppointment_throwsBadRequest() {
        final IssueEntity issue = createIssue();
        final UUID unknown = UUID.randomUUID();

        assertThrows(BadRequestException.class, () -> requestAppointment(issue, unknown));
    }

    @Test
    void reschedule_acceptAfterCancellation_throwsConflict() {
        final IssueEntity issue = createIssue();
        final IssueRequestEntity first = requestAppointment(issue, null);
        final UUID appointmentId = accept(issue, first, 0);
        final IssueRequestEntity reschedule = requestAppointment(issue, appointmentId);
        appointmentController.cancel(issue.getId(), organizationId, null, appointmentId, CONTRACTOR_USER, "weg");

        final ClientErrorException e = assertThrows(ClientErrorException.class, () -> accept(issue, reschedule, 0));
        assertEquals(409, e.getResponse().getStatus());
    }

    @Test
    void reschedule_rejected_keepsScheduledAppointment() {
        final IssueEntity issue = createIssue();
        final UUID appointmentId = accept(issue, requestAppointment(issue, null), 0);
        final IssueRequestEntity reschedule = requestAppointment(issue, appointmentId);

        issueRequestController.answerRequest(issue.getId(), reschedule.getIssueRequestId(), TENANT_USER,
            ImmutableIssueRequestResponseJson.builder().message("Passt nicht").build(), null);

        final AppointmentJson state = appointmentController
            .findAppointmentState(issue.getId(), organizationId, appointmentId).orElseThrow();
        assertEquals(AppointmentStatus.SCHEDULED, state.getStatus());
        assertEquals(0, state.getSequence());
    }

}
