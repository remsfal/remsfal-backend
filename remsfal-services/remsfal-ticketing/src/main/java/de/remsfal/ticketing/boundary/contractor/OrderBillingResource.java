package de.remsfal.ticketing.boundary.contractor;

import io.quarkus.security.Authenticated;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.util.Set;
import java.util.UUID;

import de.remsfal.core.api.ticketing.contractor.OrderBillingEndpoint;
import de.remsfal.core.json.ticketing.OrderBillingJson;
import de.remsfal.ticketing.boundary.AbstractTicketingResource;
import de.remsfal.ticketing.control.OrderBillingController;
import de.remsfal.ticketing.entity.dto.OrderBillingEntity;

@Authenticated
@RequestScoped
public class OrderBillingResource extends AbstractTicketingResource implements OrderBillingEndpoint {

    @Inject
    OrderBillingController orderBillingController;

    @Override
    public Response createOrderBilling(final UUID placementId, final OrderBillingJson billing) {
        final Set<UUID> eligibleOrgIds = resolveEligibleOrganizationIds();
        final OrderBillingEntity created = orderBillingController.createOrderBilling(
            principal, eligibleOrgIds, placementId, billing);
        return Response.created(uri.getAbsolutePath())
            .type(MediaType.APPLICATION_JSON)
            .entity(OrderBillingJson.valueOf(created))
            .build();
    }

    @Override
    public OrderBillingJson getOrderBilling(final UUID placementId) {
        final Set<UUID> eligibleOrgIds = resolveEligibleOrganizationIds();
        return OrderBillingJson.valueOf(
            orderBillingController.getOrderBillingForOrganization(eligibleOrgIds, placementId));
    }
}

