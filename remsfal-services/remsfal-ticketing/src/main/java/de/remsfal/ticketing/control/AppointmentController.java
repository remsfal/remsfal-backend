package de.remsfal.ticketing.control;

import de.remsfal.common.calendar.AppointmentCalendar;
import de.remsfal.common.model.FileUploadData;
import de.remsfal.common.util.UUIDv7;
import de.remsfal.core.json.eventing.IssueEventJson.IssueEventType;
import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.json.ticketing.ContractorTimelineJson;
import de.remsfal.core.json.ticketing.ImmutableAppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableContractorTimelineJson;
import de.remsfal.core.json.ticketing.ImmutableTenantTimelineJson;
import de.remsfal.core.json.ticketing.ImmutableTimeSlotJson;
import de.remsfal.core.json.ticketing.TenantTimelineJson;
import de.remsfal.core.model.UserContext;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.model.ticketing.AppointmentModel;
import de.remsfal.core.model.ticketing.AppointmentModel.AppointmentStatus;
import de.remsfal.core.model.ticketing.IssueRequestModel.IssueRequestType;
import de.remsfal.core.model.ticketing.MessagePurpose;
import de.remsfal.core.model.ticketing.TimeSlotModel;
import de.remsfal.ticketing.boundary.eventing.IssueEventProducer;
import de.remsfal.ticketing.entity.dao.IssueRepository;
import de.remsfal.ticketing.entity.dao.IssueRequestRepository;
import de.remsfal.ticketing.entity.dto.ContractorTimelineEntity;
import de.remsfal.ticketing.entity.dto.IssueEntity;
import de.remsfal.ticketing.entity.dto.IssueRequestEntity;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;

import org.jboss.logging.Logger;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Appointment coordination between a contractor and a tenant. Proposals are sent as issue requests of type
 * {@link IssueRequestType#APPOINTMENT}; the request is deleted once the tenant answers it. The complete course of
 * the coordination, including the resulting appointment, is persisted with its structured
 * {@link AppointmentModel} payload in both the tenant's and the contractor's timeline.
 */
@ApplicationScoped
public class AppointmentController {

    private static final Set<MessagePurpose> APPOINTMENT_STATE_PURPOSES =
        EnumSet.of(MessagePurpose.APPOINTMENT_SCHEDULED, MessagePurpose.APPOINTMENT_CANCELLED);

    @Inject
    Logger logger;

    @Inject
    IssueRepository issueRepository;

    @Inject
    IssueRequestRepository issueRequestRepository;

    @Inject
    ContractorTimelineController contractorTimelineController;

    @Inject
    TenantTimelineController tenantTimelineController;

    @Inject
    AttachmentController attachmentController;

    @Inject
    OrderManagementController orderManagementController;

    @Inject
    IssueEventProducer issueEventProducer;

    /**
     * Builds the payload of a new appointment proposal, identified by the ID of its request, and assigns IDs to
     * the proposed time slots. The appointment ID and sequence are only assigned once a time slot is accepted.
     *
     * @throws ClientErrorException 409 if an appointment request of the organization is already open
     * @throws BadRequestException  if the appointment to reschedule is not scheduled
     */
    public AppointmentJson createProposal(final UUID issueId, final UUID organizationId, final UUID proposalId,
        final AppointmentModel proposal) {
        if (proposal == null || proposal.getTimeSlots() == null) {
            throw new BadRequestException("An appointment request requires proposed time slots");
        }
        final boolean alreadyOpen = issueRequestRepository.findByIssue(issueId, organizationId).stream()
            .anyMatch(request -> request.getType() == IssueRequestType.APPOINTMENT);
        if (alreadyOpen) {
            throw new ClientErrorException("An appointment request is already open for this issue",
                Response.Status.CONFLICT);
        }

        if (proposal.getReplacesAppointmentId() != null && getScheduledAppointment(issueId, organizationId,
            proposal.getReplacesAppointmentId()).isEmpty()) {
            throw new BadRequestException("The appointment to reschedule is not scheduled");
        }

        final List<ImmutableTimeSlotJson> slots = proposal.getTimeSlots().stream()
            .map(slot -> ImmutableTimeSlotJson.builder()
                .slotId(UUIDv7.randomUUID())
                .start(slot.getStart())
                .end(slot.getEnd())
                .build())
            .toList();

        return ImmutableAppointmentJson.builder()
            .proposalId(proposalId)
            .status(AppointmentStatus.PROPOSED)
            .timeSlots(slots)
            .replacesAppointmentId(proposal.getReplacesAppointmentId())
            .build();
    }

    /**
     * Sends the event for a newly created appointment proposal. The timeline entries are written by the
     * {@link IssueRequestController} together with the request.
     */
    public void proposalCreated(final IssueEntity issue, final UUID organizationId,
        final AppointmentModel appointment, final UserModel sender) {
        sendEvent(IssueEventType.APPOINTMENT_REQUESTED, issue, organizationId, appointment, sender);
    }

    /**
     * Sends the event for a withdrawn appointment proposal. The timeline entries are written by the
     * {@link IssueRequestController} together with deleting the request.
     */
    public void proposalWithdrawn(final IssueEntity issue, final UUID organizationId,
        final AppointmentModel appointment, final UserModel sender) {
        sendEvent(IssueEventType.APPOINTMENT_WITHDRAWN, issue, organizationId, appointment, sender);
    }

    /**
     * The tenant accepts one of the proposed time slots: generates the calendar file, documents the scheduled
     * appointment in both timelines and deletes the request.
     */
    @Transactional
    public AppointmentJson accept(final IssueEntity issue, final IssueRequestEntity request, final UserModel tenant,
        final UUID selectedSlotId, final String message, final List<UUID> attachmentIds) {
        final AppointmentJson proposal = requireProposal(request);
        final TimeSlotModel slot = proposal.findTimeSlot(selectedSlotId)
            .orElseThrow(() -> new BadRequestException("The selected time slot is not part of the request"));
        if (!slot.getStart().isAfter(Instant.now())) {
            throw new BadRequestException("The selected time slot lies in the past");
        }
        // a new appointment gets a new ID; a rescheduled one keeps its ID with an incremented sequence, so
        // calendar clients update the existing entry
        UUID appointmentId = UUIDv7.randomUUID();
        int sequence = 0;
        if (proposal.getReplacesAppointmentId() != null) {
            final AppointmentJson replaced = getScheduledAppointment(issue.getId(), request.getOrganizationId(),
                proposal.getReplacesAppointmentId())
                .orElseThrow(() -> new ClientErrorException("The appointment to reschedule is no longer scheduled",
                    Response.Status.CONFLICT));
            appointmentId = replaced.getAppointmentId();
            sequence = nextSequence(replaced);
        }
        logger.infov("Scheduling appointment (issueId={0}, proposalId={1}, appointmentId={2})",
            issue.getId(), proposal.getProposalId(), appointmentId);

        final AppointmentJson scheduled = ImmutableAppointmentJson.copyOf(proposal)
            .withAppointmentId(appointmentId)
            .withSequence(sequence)
            .withStatus(AppointmentStatus.SCHEDULED)
            .withSelectedSlotId(selectedSlotId);

        final Instant now = Instant.now();
        final byte[] calendar = AppointmentCalendar.scheduled(scheduled,
            new AppointmentCalendar.EventDetails(summary(issue), request.getMessage(), null, null, now));
        final UUID calendarId = storeCalendar(issue.getId(), tenant, UserContext.TENANT, scheduled, calendar);

        final List<UUID> entryAttachments = new ArrayList<>();
        if (attachmentIds != null) {
            entryAttachments.addAll(attachmentIds);
        }
        entryAttachments.add(calendarId);

        issueRequestRepository.delete(request.getKey());
        writeTimelines(issue, request.getOrganizationId(), tenant, UserContext.TENANT, message, entryAttachments,
            scheduled);
        sendEvent(IssueEventType.APPOINTMENT_SCHEDULED, issue, request.getOrganizationId(), scheduled, tenant);
        return scheduled;
    }

    /**
     * The tenant rejects the proposal with a reason: documents the rejection in both timelines and deletes the
     * request. A scheduled appointment that the proposal should have replaced stays scheduled.
     */
    @Transactional
    public AppointmentJson reject(final IssueEntity issue, final IssueRequestEntity request, final UserModel tenant,
        final String reason, final List<UUID> attachmentIds) {
        final AppointmentJson proposal = requireProposal(request);
        if (reason == null || reason.isBlank()) {
            throw new BadRequestException("A reason is required to reject an appointment request");
        }
        logger.infov("Rejecting appointment request (issueId={0}, proposalId={1})",
            issue.getId(), proposal.getProposalId());

        final AppointmentJson rejected = ImmutableAppointmentJson.copyOf(proposal)
            .withStatus(AppointmentStatus.REJECTED)
            .withReason(reason);

        issueRequestRepository.delete(request.getKey());
        writeTimelines(issue, request.getOrganizationId(), tenant, UserContext.TENANT, reason, attachmentIds,
            rejected);
        sendEvent(IssueEventType.APPOINTMENT_REJECTED, issue, request.getOrganizationId(), rejected, tenant);
        return rejected;
    }

    /**
     * Payload documenting that the contractor withdrew an open appointment request.
     */
    public AppointmentJson withdrawn(final IssueRequestEntity request) {
        final AppointmentJson proposal = request.getAppointment();
        return proposal != null ? ImmutableAppointmentJson.copyOf(proposal).withStatus(AppointmentStatus.WITHDRAWN)
            : null;
    }

    /**
     * The contractor cancels a scheduled appointment: generates the calendar cancellation and documents it in
     * both timelines.
     */
    @Transactional
    public AppointmentJson cancel(final UUID issueId, final UUID organizationId, final UUID contractorId,
        final UUID appointmentId, final UserModel contractor, final String reason) {
        final IssueEntity issue = issueRepository.findByIssueId(issueId)
            .orElseThrow(() -> new NotFoundException("Issue not found"));
        final AppointmentJson current = findAppointmentState(issueId, organizationId, appointmentId)
            .orElseThrow(() -> new NotFoundException("Appointment not found"));
        if (current.getStatus() != AppointmentStatus.SCHEDULED) {
            throw new BadRequestException("Only scheduled appointments can be cancelled");
        }
        if (issue.getAgreementId() == null) {
            throw new BadRequestException("Issue is not linked to a rental agreement");
        }
        logger.infov("Cancelling appointment (issueId={0}, appointmentId={1})", issueId, appointmentId);

        final AppointmentJson cancelled = ImmutableAppointmentJson.copyOf(current)
            .withStatus(AppointmentStatus.CANCELLED)
            .withReason(reason)
            .withSequence(nextSequence(current));

        final byte[] calendar = AppointmentCalendar.cancelled(cancelled,
            new AppointmentCalendar.EventDetails(summary(issue), reason, null, null, Instant.now()));
        final UUID calendarId = storeCalendar(issueId, contractor, UserContext.CONTRACTOR, cancelled, calendar);

        writeTimelines(issue, organizationId, contractor, UserContext.CONTRACTOR, reason, List.of(calendarId),
            cancelled);
        issueEventProducer.sendAppointmentEvent(IssueEventType.APPOINTMENT_CANCELLED, issue, cancelled,
            contractorId, organizationId, contractor);
        return cancelled;
    }

    /**
     * Returns the current state of an appointment, i.e. the payload of the latest scheduling or cancellation
     * entry for it in the contractor timeline of the organization.
     */
    public Optional<AppointmentJson> findAppointmentState(final UUID issueId, final UUID organizationId,
        final UUID appointmentId) {
        AppointmentJson state = null;
        for (final ContractorTimelineEntity entry
            : contractorTimelineController.getTimelineEntries(issueId, organizationId)) {
            if (!APPOINTMENT_STATE_PURPOSES.contains(entry.getPurpose())) {
                continue;
            }
            final AppointmentJson appointment = entry.getAppointment();
            if (appointment != null && appointmentId.equals(appointment.getAppointmentId())) {
                // entries are ordered by their time-based UUIDv7 timeline id
                state = appointment;
            }
        }
        return Optional.ofNullable(state);
    }

    private Optional<AppointmentJson> getScheduledAppointment(final UUID issueId, final UUID organizationId,
        final UUID appointmentId) {
        return findAppointmentState(issueId, organizationId, appointmentId)
            .filter(appointment -> appointment.getStatus() == AppointmentStatus.SCHEDULED);
    }

    private static AppointmentJson requireProposal(final IssueRequestEntity request) {
        final AppointmentJson proposal = request.getAppointment();
        if (request.getType() != IssueRequestType.APPOINTMENT || proposal == null) {
            throw new BadRequestException("The request is not an appointment request");
        }
        return proposal;
    }

    private static int nextSequence(final AppointmentModel appointment) {
        return (appointment.getSequence() != null ? appointment.getSequence() : 0) + 1;
    }

    private static String summary(final IssueEntity issue) {
        return issue.getTitle() != null ? "Termin: " + issue.getTitle() : "Termin";
    }

    private UUID storeCalendar(final UUID issueId, final UserModel uploader, final UserContext uploaderContext,
        final AppointmentModel appointment, final byte[] calendar) {
        final FileUploadData file = new FileUploadData(new ByteArrayInputStream(calendar),
            AppointmentCalendar.fileName(appointment), AppointmentCalendar.MEDIA_TYPE);
        return attachmentController.addAttachment(uploader, uploaderContext, issueId, file).getAttachmentId();
    }

    /**
     * Documents an appointment state change in both timelines; the purpose follows from the appointment status.
     */
    private void writeTimelines(final IssueEntity issue, final UUID organizationId, final UserModel sender,
        final UserContext senderRole, final String message, final List<UUID> attachmentIds,
        final AppointmentJson appointment) {
        final MessagePurpose purpose = purposeOf(appointment.getStatus());
        final List<UUID> attachments = attachmentIds == null || attachmentIds.isEmpty() ? null : attachmentIds;
        final TenantTimelineJson tenantEntry = ImmutableTenantTimelineJson.builder()
            .purpose(purpose)
            .message(message)
            .appointment(appointment)
            .build();
        tenantTimelineController.createTimelineEntry(issue.getAgreementId(), issue.getId(), issue.getProjectId(),
            sender, senderRole, tenantEntry, attachments);
        final ContractorTimelineJson contractorEntry = ImmutableContractorTimelineJson.builder()
            .purpose(purpose)
            .message(message)
            .appointment(appointment)
            .build();
        contractorTimelineController.createTimelineEntry(issue.getId(), organizationId, sender, senderRole,
            contractorEntry, attachments);
    }

    private static MessagePurpose purposeOf(final AppointmentStatus status) {
        return switch (status) {
            case PROPOSED -> MessagePurpose.APPOINTMENT_REQUESTED;
            case SCHEDULED -> MessagePurpose.APPOINTMENT_SCHEDULED;
            case REJECTED -> MessagePurpose.APPOINTMENT_REJECTED;
            case WITHDRAWN -> MessagePurpose.REQUEST_WITHDRAWN;
            case CANCELLED -> MessagePurpose.APPOINTMENT_CANCELLED;
        };
    }

    private void sendEvent(final IssueEventType type, final IssueEntity issue, final UUID organizationId,
        final AppointmentModel appointment, final UserModel actor) {
        issueEventProducer.sendAppointmentEvent(type, issue, appointment,
            resolveContractorId(issue.getId(), organizationId), organizationId, actor);
    }

    private UUID resolveContractorId(final UUID issueId, final UUID organizationId) {
        try {
            return orderManagementController.getRequestForIssueByOrganizationIds(Set.of(organizationId), issueId)
                .getContractorId();
        } catch (final NotFoundException e) {
            return null;
        }
    }

}
