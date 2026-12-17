package de.remsfal.ticketing.boundary.contractor;

import de.remsfal.core.api.ticketing.contractor.ContractorAppointmentEndpoint;
import de.remsfal.core.json.ticketing.AppointmentCancellationJson;
import de.remsfal.ticketing.boundary.AbstractTicketingResource;
import de.remsfal.ticketing.control.AppointmentController;
import de.remsfal.ticketing.control.OrderManagementController;
import de.remsfal.ticketing.entity.dto.QuotationRequestEntity;

import io.quarkus.security.Authenticated;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import java.util.Set;
import java.util.UUID;

/**
 * Operations of a contractor on appointments that have already been scheduled with the tenant.
 */
@Authenticated
@RequestScoped
public class ContractorAppointmentResource extends AbstractTicketingResource
    implements ContractorAppointmentEndpoint {

    @Inject
    AppointmentController appointmentController;

    @Inject
    OrderManagementController orderManagementController;

    @Override
    public void cancelAppointment(final UUID issueId, final UUID appointmentId,
        final AppointmentCancellationJson cancellation) {
        final Set<UUID> eligibleOrgIds = resolveEligibleOrganizationIds();
        final QuotationRequestEntity quotationRequest =
            orderManagementController.getRequestForIssueByOrganizationIds(eligibleOrgIds, issueId);

        appointmentController.cancel(issueId, quotationRequest.getOrganizationId(),
            quotationRequest.getContractorId(), appointmentId, principal, cancellation.getReason());
    }

}
