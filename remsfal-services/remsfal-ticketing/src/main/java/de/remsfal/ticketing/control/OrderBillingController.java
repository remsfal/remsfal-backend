package de.remsfal.ticketing.control;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.ClientErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;

import java.util.Set;
import java.util.UUID;

import org.jboss.logging.Logger;

import de.remsfal.core.json.ticketing.OrderBillingJson;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.model.ticketing.OrderBillingModel.BillingStatus;
import de.remsfal.core.model.ticketing.OrderPlacementModel.OrderPlacementStatus;
import de.remsfal.ticketing.entity.dao.OrderBillingRepository;
import de.remsfal.ticketing.entity.dto.OrderBillingEntity;
import de.remsfal.ticketing.entity.dto.OrderPlacementEntity;

@RequestScoped
public class OrderBillingController {

    @Inject
    Logger logger;

    @Inject
    OrderBillingRepository orderBillingRepository;

    @Inject
    OrderManagementController orderManagementController;

    @Inject
    AttachmentController attachmentController;

    public OrderBillingEntity createOrderBilling(final UserModel user, final Set<UUID> organizationIds,
            final UUID placementId, final OrderBillingJson billing) {
        logger.infov("Creating order billing (placementId={0})", placementId);
        final OrderPlacementEntity placement = orderManagementController
                .getOrderPlacementForOrganization(organizationIds, placementId);
        if (placement.getStatus() != OrderPlacementStatus.CONFIRMED) {
            throw new ClientErrorException("Only confirmed order placements can be billed",
                    Response.Status.CONFLICT);
        }
        if (orderBillingRepository.findByIssueIdAndPlacementId(placement.getIssueId(), placementId).isPresent()) {
            throw new ClientErrorException("Order placement has already been billed", Response.Status.CONFLICT);
        }
        if (billing.getGrossAmount() < billing.getNetAmount()) {
            throw new BadRequestException("Gross amount must not be lower than net amount");
        }
        if (billing.getInvoiceDocumentId() != null) {
            validateInvoiceDocument(placement, billing.getInvoiceDocumentId());
        }

        final OrderBillingEntity entity = new OrderBillingEntity();
        entity.setIssueId(placement.getIssueId());
        entity.generateId();
        entity.setPlacementId(placement.getId());
        entity.setProjectId(placement.getProjectId());
        entity.setOrganizationId(placement.getOrganizationId());
        entity.setContractorId(placement.getContractorId());
        entity.setInvoiceNumber(billing.getInvoiceNumber());
        entity.setInvoiceDate(billing.getInvoiceDate());
        entity.setNetAmount(billing.getNetAmount());
        entity.setGrossAmount(billing.getGrossAmount());
        entity.setCurrency(billing.getCurrency());
        entity.setEarlyPaymentDiscount(billing.getEarlyPaymentDiscount());
        entity.setInvoiceDocumentId(billing.getInvoiceDocumentId());
        entity.setBillingStatus(BillingStatus.PAYMENT_EXPECTED);
        final OrderBillingEntity inserted = orderBillingRepository.insert(entity);
        orderManagementController.completeOrderPlacement(user, placement);
        return inserted;
    }

    public OrderBillingEntity getOrderBillingForOrganization(final Set<UUID> organizationIds,
            final UUID placementId) {
        final OrderPlacementEntity placement = orderManagementController
                .getOrderPlacementForOrganization(organizationIds, placementId);
        return getOrderBillingForPlacement(placement.getIssueId(), placementId);
    }

    public OrderBillingEntity getOrderBillingForPlacement(final UUID issueId, final UUID placementId) {
        logger.infov("Retrieving order billing (issueId={0}, placementId={1})", issueId, placementId);
        return orderBillingRepository.findByIssueIdAndPlacementId(issueId, placementId)
                .orElseThrow(() -> new NotFoundException("Order billing not found"));
    }

    private void validateInvoiceDocument(final OrderPlacementEntity placement, final UUID documentId) {
        attachmentController.getAttachment(placement.getIssueId(), documentId);
        if (!orderManagementController.getVisibleAttachmentIds(placement.getIssueId(),
                placement.getOrganizationId()).contains(documentId)) {
            throw new NotFoundException("Attachment not found");
        }
    }
}
