package de.remsfal.core.api.ticketing.contractor;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.groups.ConvertGroup;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.UUID;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import de.remsfal.core.json.ticketing.OrderBillingJson;
import de.remsfal.core.validation.PostValidation;

import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;

public interface OrderBillingEndpoint {

    String SERVICE = "billing";

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Submit the billing of an order placement as a contractor.",
               description = "Completes an order placement and submits its billing.")
    @APIResponse(responseCode = "201", description = "Order billing submitted successfully")
    @APIResponse(responseCode = "400", description = "Invalid input or unsupported file type")
    @APIResponse(responseCode = "403",
                 description = "User does not have permission to submit billing for this order placement")
    @APIResponse(responseCode = "404", description = "Placement not found")
    @APIResponse(responseCode = "405", description = "Order billing for this Placement already Exist")
    @APIResponse(responseCode = "406",
                 description = "Order placement is not CONFIRMED or a billing has already been submitted")
    Response createOrderBilling(
        @Parameter(description = "ID of the order placement", required = true)
        @PathParam("placementId") @NotNull UUID placementId,
        @Parameter(description = "Billing information", required = true)
        @Valid @ConvertGroup(to = PostValidation.class) @NotNull OrderBillingJson billing);

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Retrieve the billing of an order placement.",
              description = "Requires MANAGER role in the contractor organization.")
    @APIResponse(responseCode = "200", description = "Billing returned successfully")
    @APIResponse(responseCode = "401", description = "No user authentication provided via session cookie.")
    @APIResponse(responseCode = "403", description = "User is not authorized.")
    @APIResponse(responseCode = "404", description = "Order placement not found or not billed yet")
    OrderBillingJson getOrderBilling(
        @Parameter(description = "ID of the order placement", required = true)
        @PathParam("placementId") @NotNull UUID placementId
    );
}
