package de.remsfal.ticketing.control;

import de.remsfal.common.util.UUIDv7;
import de.remsfal.core.json.ticketing.ContractorTimelineJson;
import de.remsfal.core.json.ticketing.ImmutableContractorTimelineJson;
import de.remsfal.core.json.ticketing.ImmutableTenantTimelineJson;
import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.json.ticketing.IssueRequestJson;
import de.remsfal.core.json.ticketing.IssueRequestResponseJson;
import de.remsfal.core.json.ticketing.TenantTimelineJson;
import de.remsfal.core.model.UserContext;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.model.ticketing.IssueRequestModel.IssueRequestType;
import de.remsfal.core.model.ticketing.MessagePurpose;
import de.remsfal.ticketing.entity.dao.IssueRepository;
import de.remsfal.ticketing.entity.dao.IssueRequestRepository;
import de.remsfal.ticketing.entity.dto.IssueEntity;
import de.remsfal.ticketing.entity.dto.IssueRequestEntity;
import de.remsfal.ticketing.entity.dto.IssueRequestKey;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.NotFoundException;

import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class IssueRequestController {

    private static final String ISSUE_NOT_FOUND = "Issue not found";
    private static final String ISSUE_REQUEST_NOT_FOUND = "Issue request not found";

    @Inject
    Logger logger;

    @Inject
    IssueRequestRepository issueRequestRepository;

    @Inject
    IssueRepository issueRepository;

    @Inject
    ContractorTimelineController contractorTimelineController;

    @Inject
    TenantTimelineController tenantTimelineController;

    @Inject
    AppointmentController appointmentController;

    public List<IssueRequestEntity> getRequestsForContractor(final UUID issueId, final UUID organizationId) {
        logger.infov("Retrieving issue requests (issueId={0}, organizationId={1})", issueId, organizationId);
        return issueRequestRepository.findByIssue(issueId, organizationId);
    }

    public List<IssueRequestEntity> getRequestsForTenant(final UUID issueId) {
        logger.infov("Retrieving issue requests (issueId={0})", issueId);
        return issueRequestRepository.findByIssueIdOnly(issueId);
    }

    @Transactional
    public IssueRequestEntity createRequest(final UUID issueId, final UUID organizationId,
        final UserModel sender, final IssueRequestJson request, final List<UUID> attachmentIds) {
        logger.infov("Creating issue request (issueId={0}, organizationId={1})", issueId, organizationId);

        final IssueEntity issue = issueRepository.findByIssueId(issueId)
            .orElseThrow(() -> new NotFoundException(ISSUE_NOT_FOUND));
        if (issue.getAgreementId() == null || !Boolean.TRUE.equals(issue.isVisibleToTenants())) {
            throw new BadRequestException("Issue is not visible to a tenant, cannot request a tenant response");
        }
        final UUID issueRequestId = UUIDv7.randomUUID();
        final IssueRequestType type = request.getType() != null ? request.getType() : IssueRequestType.MESSAGE;
        AppointmentJson appointment = null;
        if (type == IssueRequestType.APPOINTMENT) {
            appointment = appointmentController.createProposal(issueId, organizationId, issueRequestId,
                request.getAppointment());
        } else if (request.getAppointment() != null) {
            throw new BadRequestException("Only appointment requests may contain an appointment");
        }
        final MessagePurpose purpose = type == IssueRequestType.APPOINTMENT
            ? MessagePurpose.APPOINTMENT_REQUESTED : MessagePurpose.REQUEST_CREATED;

        final IssueRequestKey key = new IssueRequestKey();
        key.setIssueId(issueId);
        key.setOrganizationId(organizationId);
        key.setIssueRequestId(issueRequestId);

        final IssueRequestEntity entity = new IssueRequestEntity();
        entity.setKey(key);
        entity.setAgreementId(issue.getAgreementId());
        entity.setType(type);
        entity.setMessage(request.getMessage());
        entity.setAppointment(appointment);
        entity.setAttachmentIds(attachmentIds);

        final Instant now = Instant.now();
        entity.setCreatedAt(now);
        entity.setModifiedAt(now);

        final IssueRequestEntity inserted = issueRequestRepository.insert(entity);

        final ContractorTimelineJson entry = ImmutableContractorTimelineJson.builder()
            .purpose(purpose)
            .message(request.getMessage())
            .appointment(appointment)
            .build();
        contractorTimelineController.createTimelineEntry(issueId, organizationId, sender,
            UserContext.CONTRACTOR, entry, attachmentIds);

        final TenantTimelineJson tenantEntry = ImmutableTenantTimelineJson.builder()
            .purpose(purpose)
            .message(request.getMessage())
            .appointment(appointment)
            .build();
        tenantTimelineController.createTimelineEntry(issue.getAgreementId(), issueId, issue.getProjectId(),
            sender, UserContext.CONTRACTOR, tenantEntry, inserted.getAttachmentIds());

        if (appointment != null) {
            appointmentController.proposalCreated(issue, organizationId, appointment, sender);
        }
        return inserted;
    }

    @Transactional
    public void deleteRequest(final UUID issueId, final UUID organizationId, final UUID issueRequestId,
        final UserModel sender) {
        logger.infov("Deleting issue request (issueId={0}, organizationId={1}, issueRequestId={2})",
            issueId, organizationId, issueRequestId);

        final IssueRequestKey key = new IssueRequestKey();
        key.setIssueId(issueId);
        key.setOrganizationId(organizationId);
        key.setIssueRequestId(issueRequestId);

        final IssueRequestEntity entity = issueRequestRepository.findById(key)
            .orElseThrow(() -> new NotFoundException(ISSUE_REQUEST_NOT_FOUND));
        final IssueEntity issue = issueRepository.findByIssueId(issueId)
            .orElseThrow(() -> new NotFoundException(ISSUE_NOT_FOUND));

        issueRequestRepository.delete(key);
        final AppointmentJson withdrawn = appointmentController.withdrawn(entity);

        final ContractorTimelineJson entry = ImmutableContractorTimelineJson.builder()
            .purpose(MessagePurpose.REQUEST_WITHDRAWN)
            .message(entity.getMessage())
            .appointment(withdrawn)
            .build();
        contractorTimelineController.createTimelineEntry(issueId, organizationId, sender,
            UserContext.CONTRACTOR, entry, null);

        final TenantTimelineJson tenantEntry = ImmutableTenantTimelineJson.builder()
            .purpose(MessagePurpose.REQUEST_WITHDRAWN)
            .message(entity.getMessage())
            .appointment(withdrawn)
            .build();
        tenantTimelineController.createTimelineEntry(entity.getAgreementId(), issueId, issue.getProjectId(),
            sender, UserContext.CONTRACTOR, tenantEntry, null);

        if (withdrawn != null) {
            appointmentController.proposalWithdrawn(issue, organizationId, withdrawn, sender);
        }
    }

    @Transactional
    public void answerRequest(final UUID issueId, final UUID issueRequestId, final UserModel sender,
        final IssueRequestResponseJson response, final List<UUID> attachmentIds) {
        logger.infov("Answering issue request (issueId={0}, issueRequestId={1})", issueId, issueRequestId);

        final IssueRequestEntity entity = issueRequestRepository.findByIssueAndRequestId(issueId, issueRequestId)
            .orElseThrow(() -> new NotFoundException(ISSUE_REQUEST_NOT_FOUND));
        final IssueEntity issue = issueRepository.findByIssueId(issueId)
            .orElseThrow(() -> new NotFoundException(ISSUE_NOT_FOUND));
        if (entity.getAgreementId() == null || !entity.getAgreementId().equals(issue.getAgreementId())) {
            throw new ForbiddenException("The request is not addressed to the tenants of this issue");
        }

        if (entity.getType() == IssueRequestType.APPOINTMENT) {
            if (response.getSelectedSlotId() != null) {
                appointmentController.accept(issue, entity, sender, response.getSelectedSlotId(),
                    response.getMessage(), attachmentIds);
            } else {
                appointmentController.reject(issue, entity, sender, response.getMessage(), attachmentIds);
            }
            return;
        }
        if (response.getMessage() == null || response.getMessage().isBlank()) {
            throw new BadRequestException("A message is required to answer the request");
        }
        if (response.getSelectedSlotId() != null) {
            throw new BadRequestException("A time slot can only be selected for appointment requests");
        }

        issueRequestRepository.delete(entity.getKey());

        tenantTimelineController.createTimelineEntry(entity.getAgreementId(), issueId, issue.getProjectId(),
            sender, UserContext.TENANT, MessagePurpose.REQUEST_ANSWERED, response.getMessage(), attachmentIds);

        final ContractorTimelineJson entry = ImmutableContractorTimelineJson.builder()
            .purpose(MessagePurpose.REQUEST_ANSWERED)
            .message(response.getMessage())
            .build();
        contractorTimelineController.createTimelineEntry(issueId, entity.getOrganizationId(), sender,
            UserContext.TENANT, entry, attachmentIds);
    }

}
