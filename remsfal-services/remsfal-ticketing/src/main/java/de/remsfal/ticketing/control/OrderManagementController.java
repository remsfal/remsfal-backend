package de.remsfal.ticketing.control;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;

import org.jboss.logging.Logger;

import de.remsfal.core.json.ContractorJson;
import de.remsfal.core.json.ImmutableUserJson;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.eventing.IssueEventJson;
import de.remsfal.core.json.project.TenantJson;
import de.remsfal.core.json.ticketing.ContractorTimelineJson;
import de.remsfal.core.json.ticketing.CreateQuotationRequestJson;
import de.remsfal.core.json.ticketing.ImmutableContractorTimelineJson;
import de.remsfal.core.json.ticketing.OrderPlacementJson;
import de.remsfal.core.json.ticketing.QuotationJson;
import de.remsfal.core.json.ticketing.QuotationRequestJson;
import de.remsfal.core.model.UserContext;
import de.remsfal.core.model.ticketing.IssueModel;
import de.remsfal.core.model.ticketing.MessagePurpose;
import de.remsfal.core.model.ticketing.OrderPlacementModel.OrderPlacementStatus;
import de.remsfal.core.model.AddressModel;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.model.ticketing.QuotationModel.QuotationStatus;
import de.remsfal.core.model.ticketing.QuotationRequestModel.RequestStatus;
import de.remsfal.ticketing.boundary.eventing.IssueEventProducer;
import de.remsfal.ticketing.entity.dao.IssueRepository;
import de.remsfal.ticketing.entity.dao.OrderPlacementRepository;
import de.remsfal.ticketing.entity.dao.QuotationRepository;
import de.remsfal.ticketing.entity.dao.QuotationRequestRepository;
import de.remsfal.ticketing.entity.dto.IssueEntity;
import de.remsfal.ticketing.entity.dto.OrderPlacementEntity;
import de.remsfal.ticketing.entity.dto.QuotationEntity;
import de.remsfal.ticketing.entity.dto.QuotationKey;
import de.remsfal.ticketing.entity.dto.QuotationRequestEntity;
import de.remsfal.ticketing.entity.dto.QuotationRequestKey;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;


@RequestScoped
public class OrderManagementController {

    static final String QUOTATION_REQUEST_NOT_FOUND = "Quotation request not found";

    private static final Set<RequestStatus> OPEN_REQUEST_STATUSES = Set.of(
        RequestStatus.REQUESTED,
        RequestStatus.VIEWING_REQUIRED,
        RequestStatus.CONSULTATION_REQUIRED
    );

    @Inject
    Logger logger;

    @Inject
    IssueRepository issueRepository;

    @Inject
    QuotationRequestRepository quotationRequestRepository;

    @Inject
    QuotationRepository quotationRepository;

    @Inject
    OrderPlacementRepository orderPlacementRepository;

    @Inject
    IssueEventProducer issueEventProducer;

    @Inject
    ContractorTimelineController contractorTimelineController;

    @Inject
    AttachmentController attachmentController;

    private IssueModel findIssue(final UUID issueId) {
        return issueRepository.findByIssueId(issueId).orElse(null);
    }

    public List<QuotationRequestEntity> createRequestsForQuotation(final UserModel user, final UUID issueId,
        final CreateQuotationRequestJson createRequest) {
        IssueEntity issue = issueRepository.findByIssueId(issueId)
            .orElseThrow(() -> new NotFoundException("Issue not found"));
        // verify all attachments up front so an unknown ID fails before any request is created
        final List<UUID> attachmentIds = createRequest.getAttachmentIds() == null ? List.of()
            : createRequest.getAttachmentIds().stream().distinct()
                .map(attachmentId -> attachmentController.getAttachment(issueId, attachmentId).getAttachmentId())
                .toList();
        final List<QuotationRequestEntity> existingRequests = quotationRequestRepository.findByIssueId(issueId);
        return createRequest.getContractors().stream().distinct()
            .map(contractor -> createRequestForQuotation(issue, existingRequests, contractor, user,
                createRequest.getScopeOfWork(), attachmentIds))
            .toList();
    }

    private QuotationRequestEntity createRequestForQuotation(final IssueEntity issue,
        final List<QuotationRequestEntity> existingRequests, final ContractorJson contractor, final UserModel user,
        final String scopeOfWork, final List<UUID> attachmentIds) {
        withdrawOpenRequests(issue, existingRequests, contractor, user);
        QuotationRequestEntity request = new QuotationRequestEntity();
        request.generateId();
        request.setIssueId(issue.getId());
        request.setProjectId(issue.getProjectId());
        request.setInitiatorId(user.getId());
        request.setInitiatedBy(user.getName());
        request.setContractorId(contractor.getId());
        request.setOrganizationId(contractor.getOrganizationId());
        request.setContractorName(contractor.getName());
        request.setScopeOfWork(scopeOfWork);
        request.setRentalUnitType(issue.getRentalUnitType());
        request.setStatus(RequestStatus.REQUESTED);
        request.setAttachmentIds(attachmentIds.isEmpty() ? null : attachmentIds);
        final QuotationRequestEntity inserted = quotationRequestRepository.insert(request);
        issueEventProducer.sendQuotationRequestCreated(issue, QuotationRequestJson.valueOf(inserted), user);
        writeContractorTimelineEntry(issue.getId(), inserted.getOrganizationId(), user, UserContext.MANAGER,
            MessagePurpose.QUOTATION_REQUESTED, scopeOfWork != null ? scopeOfWork : "",
            inserted.getAttachmentIds());
        return inserted;
    }

    /**
     * Completes a freshly created quotation request with the project, rental unit and tenant data
     * that the platform service added to the {@code QUOTATION_REQUEST_CREATED} event.
     */
    public void enrichRequestForQuotation(final IssueEventJson event) {
        final UUID requestId = event.getQuotationRequest() != null ? event.getQuotationRequest().getId() : null;
        if (requestId == null) {
            logger.warnv("Skipping quotation request enrichment without request (issueId={0})",
                event.getIssueId());
            return;
        }
        final QuotationRequestEntity entity = quotationRequestRepository
            .findById(requestKey(event.getIssueId(), requestId)).orElse(null);
        if (entity == null) {
            logger.warnv("Skipping enrichment of unknown quotation request (issueId={0}, requestId={1})",
                event.getIssueId(), requestId);
            return;
        }
        if (event.getProject() != null) {
            entity.setProjectOwner(event.getProject().getOwner());
            entity.setProjectCareOf(event.getProject().getCareOf());
            final AddressModel billingAddress = event.getProject().getBillingAddress();
            if (billingAddress != null) {
                entity.setProjectBillingAddress1(billingAddress.getAddressLine1());
                entity.setProjectBillingAddress2(billingAddress.getAddressLine2());
                entity.setProjectBillingAddress3(billingAddress.getAddressLine3());
            }
        }
        final AddressModel placeOfPerformance = event.getPlaceOfPerformance();
        if (placeOfPerformance != null) {
            entity.setPlaceOfPerformanceAddress1(placeOfPerformance.getAddressLine1());
            entity.setPlaceOfPerformanceAddress2(placeOfPerformance.getAddressLine2());
            entity.setPlaceOfPerformanceAddress3(placeOfPerformance.getAddressLine3());
        }
        if (event.getRentalUnit() != null) {
            entity.setRentalUnitTitle(event.getRentalUnit().getTitle());
            entity.setRentalUnitLocation(event.getRentalUnit().getLocation());
        }
        if (event.getRentalAgreement() != null && event.getRentalAgreement().getTenants() != null) {
            entity.setTenants(event.getRentalAgreement().getTenants().stream()
                .map(this::toUserJson)
                .toList());
        }
        quotationRequestRepository.update(entity);
        logger.infov("Enriched quotation request (issueId={0}, requestId={1})", event.getIssueId(), requestId);
    }

    public List<QuotationRequestEntity> getRequestsForQuotation(final UUID issueId) {
        logger.infov("Retrieving quotation requests for issue (issueId={0})", issueId);
        return quotationRequestRepository.findByIssueId(issueId);
    }

    public QuotationRequestEntity getRequestForQuotation(final UUID issueId, final UUID requestId) {
        logger.infov("Retrieving quotation request (issueId={0}, requestId={1})", issueId, requestId);
        return quotationRequestRepository.findById(requestKey(issueId, requestId))
            .orElseThrow(() -> new NotFoundException(QUOTATION_REQUEST_NOT_FOUND));
    }

    public QuotationRequestEntity updateRequestForQuotation(final UserModel user, final UUID issueId,
        final UUID requestId,
        final QuotationRequestJson body) {
        QuotationRequestEntity entity = mergeQuotationRequestFields(body, getRequestForQuotation(issueId, requestId));
        final QuotationRequestEntity updated = quotationRequestRepository.update(entity);
        issueEventProducer.sendQuotationRequestStatusChanged(findIssue(entity.getIssueId()),
            QuotationRequestJson.valueOf(updated), user);
        if (body.getStatus() != null) {
            writeContractorTimelineEntry(updated.getIssueId(), updated.getOrganizationId(), user,
                UserContext.MANAGER, MessagePurpose.STATUS_CHANGED, updated.getStatus().name());
        }
        return updated;
    }

    public QuotationRequestEntity updateRequestForQuotationByContractor(final UserModel user,
        final Set<UUID> organizationIds, final UUID requestId, final QuotationRequestJson body) {
        if (body.getStatus() == null) {
            throw new BadRequestException("Status must be provided");
        }
        validateAllowedStatus(body.getStatus(), Set.of(
            RequestStatus.VIEWING_REQUIRED,
            RequestStatus.CONSULTATION_REQUIRED,
            RequestStatus.REJECTED,
            RequestStatus.SUBMITTED
        ), "Contractor can only set status to VIEWING_REQUIRED,"
            + " CONSULTATION_REQUIRED, REJECTED, or SUBMITTED");
        final QuotationRequestEntity entity = findByOrganizationIds(organizationIds,
            quotationRequestRepository::findByOrganizationId,
            r -> requestId.equals(r.getRequestId()),
            () -> new NotFoundException(QUOTATION_REQUEST_NOT_FOUND));
        entity.setStatus(body.getStatus());
        final QuotationRequestEntity updated = quotationRequestRepository.update(entity);
        issueEventProducer.sendQuotationRequestStatusChanged(findIssue(entity.getIssueId()),
            QuotationRequestJson.valueOf(updated), user);
        writeContractorTimelineEntry(updated.getIssueId(), updated.getOrganizationId(), user,
            UserContext.CONTRACTOR, MessagePurpose.STATUS_CHANGED, updated.getStatus().name());
        return updated;
    }

    public List<QuotationRequestEntity> getRequestsForQuotationByOrganizationIds(
        final Set<UUID> organizationIds) {
        logger.infov("Retrieving quotation requests for organizations (count={0})", organizationIds.size());
        return findAllByOrganizationIds(organizationIds, quotationRequestRepository::findByOrganizationId);
    }

    public QuotationRequestEntity getRequestForQuotationByOrganizationIds(final Set<UUID> organizationIds,
        final UUID requestId) {
        return findByOrganizationIds(organizationIds, quotationRequestRepository::findByOrganizationId,
            r -> requestId.equals(r.getRequestId()),
            () -> new NotFoundException(QUOTATION_REQUEST_NOT_FOUND));
    }

    public QuotationRequestEntity getRequestForIssueByOrganizationIds(final Set<UUID> organizationIds,
        final UUID issueId) {
        return quotationRequestRepository.findByIssueId(issueId).stream()
            .filter(r -> r.getOrganizationId() != null && organizationIds.contains(r.getOrganizationId()))
            .findFirst()
            .orElseThrow(() -> new NotFoundException(QUOTATION_REQUEST_NOT_FOUND));
    }

    /**
     * Attachments are only visible to a contractor if they are referenced by the contractor timeline,
     * or by a quotation request, quotation or order placement of the contractor's organization for the issue.
     */
    public Set<UUID> getVisibleAttachmentIds(final UUID issueId, final UUID organizationId) {
        final Set<UUID> visible = new HashSet<>(
            contractorTimelineController.getVisibleAttachmentIds(issueId, organizationId));
        collectAttachmentIds(visible, quotationRequestRepository.findByIssueId(issueId), organizationId,
            QuotationRequestEntity::getOrganizationId, QuotationRequestEntity::getAttachmentIds);
        collectAttachmentIds(visible, quotationRepository.findByIssueId(issueId), organizationId,
            QuotationEntity::getOrganizationId, QuotationEntity::getAttachmentIds);
        collectAttachmentIds(visible, orderPlacementRepository.findByIssueId(issueId), organizationId,
            OrderPlacementEntity::getOrganizationId, OrderPlacementEntity::getAttachmentIds);
        return visible;
    }

    public QuotationEntity createQuotationByContractor(final UserModel user, final Set<UUID> organizationIds,
        final UUID requestId,
        final QuotationJson body) {
        final QuotationRequestEntity request = findByOrganizationIds(organizationIds,
            quotationRequestRepository::findByOrganizationId,
            r -> requestId.equals(r.getRequestId()),
            () -> new NotFoundException(QUOTATION_REQUEST_NOT_FOUND));

        final QuotationEntity quotation = buildQuotation(user, request, body);
        if (body.getAttachmentIds() != null && !body.getAttachmentIds().isEmpty()) {
            final List<UUID> attachmentIds = body.getAttachmentIds().stream().distinct().toList();
            if (!getVisibleAttachmentIds(request.getIssueId(), request.getOrganizationId())
                .containsAll(attachmentIds)) {
                throw new BadRequestException("Quotation references attachments not shared with the contractor");
            }
            quotation.setAttachmentIds(attachmentIds);
        }
        final QuotationEntity inserted = quotationRepository.insert(quotation);
        issueEventProducer.sendQuotationCreated(findIssue(request.getIssueId()), QuotationJson.valueOf(inserted),
            user);
        return inserted;
    }

    public OrderPlacementEntity placeOrder(final UserModel user, final UUID issueId, final UUID quotationId) {
        QuotationEntity quotation = quotationRepository.findById(quotationKey(issueId, quotationId))
            .orElseThrow(() -> new NotFoundException("Quotation not found"));

        final OrderPlacementEntity inserted = orderPlacementRepository.insert(
            buildOrderPlacement(user, issueId, quotationId, quotation));
        issueEventProducer.sendOrderPlaced(findIssue(issueId), OrderPlacementJson.valueOf(inserted),
            user);

        writeContractorTimelineEntry(issueId, quotation.getOrganizationId(), user, UserContext.MANAGER,
            MessagePurpose.ORDER_PLACED, "");

        return inserted;
    }

    public List<QuotationEntity> getQuotationsByIssue(final UUID issueId) {
        logger.infov("Retrieving quotations for issue (issueId={0})", issueId);
        return quotationRepository.findByIssueId(issueId);
    }

    public QuotationEntity getQuotation(final UUID issueId, final UUID quotationId) {
        logger.infov("Retrieving quotation (issueId={0}, quotationId={1})", issueId, quotationId);
        return quotationRepository.findById(quotationKey(issueId, quotationId))
            .orElseThrow(() -> new NotFoundException("Quotation not found"));
    }

    public List<OrderPlacementEntity> getOrderPlacementsByIssue(final UUID issueId) {
        logger.infov("Retrieving order placements for issue (issueId={0})", issueId);
        return orderPlacementRepository.findByIssueId(issueId);
    }

    public OrderPlacementEntity getOrderPlacementForIssue(final UUID issueId, final UUID orderId) {
        logger.infov("Retrieving order placement (issueId={0}, orderId={1})", issueId, orderId);
        return orderPlacementRepository.findByIssueIdAndId(issueId, orderId)
            .orElseThrow(() -> new NotFoundException("Order placement not found"));
    }

    public void withdrawOrderPlacement(final UserModel user, final UUID issueId, final UUID orderId) {
        OrderPlacementEntity placement = getOrderPlacementForIssue(issueId, orderId);
        if (placement.getStatus() == OrderPlacementStatus.COMPLETED) {
            throw new ClientErrorException("Completed order placements cannot be withdrawn",
                                           Response.Status.CONFLICT);
        }
        placement.setStatus(OrderPlacementStatus.WITHDRAWN);
        final OrderPlacementEntity updated = orderPlacementRepository.update(placement);
        issueEventProducer.sendOrderPlacementWithdrawn(findIssue(issueId), OrderPlacementJson.valueOf(updated),
            user);
        writeContractorTimelineEntry(issueId, updated.getOrganizationId(), user, UserContext.MANAGER,
            MessagePurpose.STATUS_CHANGED, updated.getStatus().name());
    }

    public List<QuotationEntity> getQuotationsByOrganizationIds(final Set<UUID> organizationIds) {
        logger.infov("Retrieving quotations for organizations (count={0})", organizationIds.size());
        return findAllByOrganizationIds(organizationIds, quotationRepository::findByOrganizationId);
    }

    public QuotationEntity getQuotationForOrganization(final Set<UUID> organizationIds,
        final UUID quotationId) {
        return findByOrganizationIds(organizationIds, quotationRepository::findByOrganizationId,
            q -> quotationId.equals(q.getId()),
            () -> new NotFoundException("Quotation not found"));
    }

    /**
     * @param statuses only placements with one of these statuses are returned; {@code null} or empty returns all
     */
    public List<OrderPlacementEntity> getOrderPlacementsByOrganizationIds(final Set<UUID> organizationIds,
        final List<OrderPlacementStatus> statuses) {
        logger.infov("Retrieving order placements for organizations (count={0}, statuses={1})",
            organizationIds.size(), statuses);
        final List<OrderPlacementEntity> placements =
            findAllByOrganizationIds(organizationIds, orderPlacementRepository::findByOrganizationId);
        if (statuses == null || statuses.isEmpty()) {
            return placements;
        }
        return placements.stream()
            .filter(p -> statuses.contains(p.getStatus()))
            .toList();
    }

    public OrderPlacementEntity getOrderPlacementForOrganization(final Set<UUID> organizationIds,
        final UUID placementId) {
        return findByOrganizationIds(organizationIds, orderPlacementRepository::findByOrganizationId,
            p -> placementId.equals(p.getId()),
            () -> new NotFoundException("Order placement not found"));
    }

    public OrderPlacementEntity updateOrderPlacementStatus(final UserModel user, final Set<UUID> organizationIds,
        final UUID placementId, final OrderPlacementStatus status) {
        validateAllowedStatus(status, Set.of(
            OrderPlacementStatus.CONFIRMED,
            OrderPlacementStatus.REJECTED
        ), "Contractor can only set status to CONFIRMED or REJECTED");
        OrderPlacementEntity placement = getOrderPlacementForOrganization(organizationIds, placementId);
        placement.setStatus(status);
        placement.setConfirmorId(user.getId());
        placement.setConfirmedBy(user.getName());
        final OrderPlacementEntity updated = orderPlacementRepository.update(placement);
        issueEventProducer.sendOrderPlacementStatusChangedByContractor(findIssue(placement.getIssueId()),
            OrderPlacementJson.valueOf(updated), user);
        writeContractorTimelineEntry(updated.getIssueId(), updated.getOrganizationId(), user,
            UserContext.CONTRACTOR, MessagePurpose.STATUS_CHANGED, updated.getStatus().name());
        return updated;
    }

    public OrderPlacementEntity completeOrderPlacement(final UserModel user, final OrderPlacementEntity placement) {
        placement.setStatus(OrderPlacementStatus.COMPLETED);
        final OrderPlacementEntity updated = orderPlacementRepository.update(placement);
        issueEventProducer.sendOrderPlacementStatusChangedByContractor(findIssue(updated.getIssueId()),
                                                                       OrderPlacementJson.valueOf(updated), user);
        writeContractorTimelineEntry(updated.getIssueId(), updated.getOrganizationId(), user,
                                     UserContext.CONTRACTOR, MessagePurpose.STATUS_CHANGED, updated.getStatus().name());
        return updated;
    }
    
    private void withdrawOpenRequests(final IssueEntity issue, final List<QuotationRequestEntity> existingRequests,
        final ContractorJson contractor, final UserModel user) {
        existingRequests.stream()
            .filter(r -> contractor.getId().equals(r.getContractorId()))
            .filter(r -> OPEN_REQUEST_STATUSES.contains(r.getStatus()))
            .forEach(oldRequest -> {
                oldRequest.setStatus(RequestStatus.WITHDRAWN);
                quotationRequestRepository.update(oldRequest);
                issueEventProducer.sendQuotationRequestStatusChanged(issue,
                    QuotationRequestJson.valueOf(oldRequest), user);
                writeContractorTimelineEntry(issue.getId(), oldRequest.getOrganizationId(), user,
                    UserContext.MANAGER, MessagePurpose.STATUS_CHANGED, RequestStatus.WITHDRAWN.name());
            });
    }

    private QuotationRequestEntity mergeQuotationRequestFields(final QuotationRequestJson body,
        final QuotationRequestEntity entity) {
        if (body.getScopeOfWork() != null) {
            entity.setScopeOfWork(body.getScopeOfWork());
        }
        if (body.getStatus() != null) {
            if (body.getStatus() != RequestStatus.WITHDRAWN) {
                throw new BadRequestException("Manager can only set status to WITHDRAWN");
            }
            entity.setStatus(body.getStatus());
        }
        return entity;
    }

    private UserJson toUserJson(final TenantJson tenant) {
        return ImmutableUserJson.builder()
            .id(tenant.getUserId())
            .firstName(tenant.getFirstName())
            .lastName(tenant.getLastName())
            .email(tenant.getEmail())
            .mobilePhoneNumber(tenant.getMobilePhoneNumber())
            .businessPhoneNumber(tenant.getBusinessPhoneNumber())
            .privatePhoneNumber(tenant.getPrivatePhoneNumber())
            .build();
    }

    private QuotationRequestKey requestKey(final UUID issueId, final UUID requestId) {
        QuotationRequestKey key = new QuotationRequestKey();
        key.setIssueId(issueId);
        key.setRequestId(requestId);
        return key;
    }

    private QuotationKey quotationKey(final UUID issueId, final UUID quotationId) {
        QuotationKey key = new QuotationKey();
        key.setIssueId(issueId);
        key.setQuotationId(quotationId);
        return key;
    }

    private QuotationEntity buildQuotation(final UserModel user, final QuotationRequestEntity request,
        final QuotationJson body) {
        QuotationEntity quotation = new QuotationEntity();
        quotation.generateId();
        quotation.setIssueId(request.getIssueId());
        quotation.setRequestId(request.getRequestId());
        quotation.setProjectId(request.getProjectId());
        quotation.setProjectOwner(request.getProjectOwner());
        quotation.setProjectCareOf(request.getProjectCareOf());
        quotation.setProjectBillingAddress1(request.getProjectBillingAddress1());
        quotation.setProjectBillingAddress2(request.getProjectBillingAddress2());
        quotation.setProjectBillingAddress3(request.getProjectBillingAddress3());
        quotation.setOffererId(user.getId());
        quotation.setOfferedBy(user.getName());
        quotation.setContractorId(request.getContractorId());
        quotation.setContractorName(request.getContractorName());
        quotation.setOrganizationId(request.getOrganizationId());
        quotation.setValidUntil(body.getValidUntil());
        quotation.setStatus(body.getStatus() != null ? body.getStatus() : QuotationStatus.VALID);
        return quotation;
    }

    private OrderPlacementEntity buildOrderPlacement(final UserModel user, final UUID issueId, final UUID quotationId,
        final QuotationEntity quotation) {
        OrderPlacementEntity orderPlacement = new OrderPlacementEntity();
        orderPlacement.generateId();
        orderPlacement.setIssueId(issueId);
        orderPlacement.setQuotationId(quotationId);
        orderPlacement.setProjectId(quotation.getProjectId());
        orderPlacement.setProjectOwner(quotation.getProjectOwner());
        orderPlacement.setProjectCareOf(quotation.getProjectCareOf());
        orderPlacement.setProjectBillingAddress1(quotation.getProjectBillingAddress1());
        orderPlacement.setProjectBillingAddress2(quotation.getProjectBillingAddress2());
        orderPlacement.setProjectBillingAddress3(quotation.getProjectBillingAddress3());
        orderPlacement.setOrdererId(user.getId());
        orderPlacement.setOrderedBy(user.getName());
        orderPlacement.setContractorId(quotation.getContractorId());
        orderPlacement.setContractorName(quotation.getContractorName());
        orderPlacement.setOrganizationId(quotation.getOrganizationId());
        orderPlacement.setStatus(OrderPlacementStatus.PLACED);
        orderPlacement.setAttachmentIds(quotation.getAttachmentIds());
        return orderPlacement;
    }

    private <T> void collectAttachmentIds(final Set<UUID> target, final List<T> processes,
        final UUID organizationId, final Function<T, UUID> organizationIdOf,
        final Function<T, List<UUID>> attachmentIdsOf) {
        processes.stream()
            .filter(process -> organizationId.equals(organizationIdOf.apply(process)))
            .map(attachmentIdsOf)
            .filter(Objects::nonNull)
            .forEach(target::addAll);
    }

    private <T> List<T> findAllByOrganizationIds(final Set<UUID> organizationIds,
        final Function<UUID, List<T>> finder) {
        return organizationIds.stream()
            .flatMap(orgId -> finder.apply(orgId).stream())
            .toList();
    }

    private <T> T findByOrganizationIds(final Set<UUID> organizationIds, final Function<UUID, List<T>> finder,
        final Predicate<T> matcher, final Supplier<? extends RuntimeException> notFound) {
        return findAllByOrganizationIds(organizationIds, finder).stream()
            .filter(matcher)
            .findFirst()
            .orElseThrow(notFound);
    }

    private <T> void validateAllowedStatus(final T status, final Set<T> allowedStatuses, final String message) {
        if (!allowedStatuses.contains(status)) {
            throw new BadRequestException(message);
        }
    }

    private void writeContractorTimelineEntry(final UUID issueId, final UUID organizationId,
        final UserModel sender, final UserContext senderRole,
        final MessagePurpose purpose, final String message) {
        writeContractorTimelineEntry(issueId, organizationId, sender, senderRole, purpose, message, null);
    }

    private void writeContractorTimelineEntry(final UUID issueId, final UUID organizationId,
        final UserModel sender, final UserContext senderRole,
        final MessagePurpose purpose, final String message, final List<UUID> attachmentIds) {
        if (organizationId == null) {
            return;
        }
        final ContractorTimelineJson entry = ImmutableContractorTimelineJson.builder()
            .purpose(purpose)
            .message(message)
            .build();
        contractorTimelineController.createTimelineEntry(issueId, organizationId, sender, senderRole, entry,
            attachmentIds);
    }

}
