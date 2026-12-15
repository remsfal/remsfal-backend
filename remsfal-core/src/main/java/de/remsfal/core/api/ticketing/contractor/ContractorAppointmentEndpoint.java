package de.remsfal.core.api.ticketing.contractor;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;

import java.util.UUID;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

import de.remsfal.core.json.ticketing.AppointmentCancellationJson;

/**
 * Operations of a contractor on appointments that have already been scheduled with the tenant.
 * Proposing appointments is done via {@link ContractorIssueRequestEndpoint}.
 */
public interface ContractorAppointmentEndpoint {

    String SERVICE = "appointments";

    @POST
    @Path("/{appointmentId}/cancellation")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(summary = "Cancel a scheduled appointment.",
        description = "Records the cancellation with its reason in both the contractor's and the tenant's timeline"
            + " and attaches an iCalendar (.ics) cancellation to both entries.")
    @APIResponse(responseCode = "204", description = "Appointment cancelled successfully")
    @APIResponse(responseCode = "400", description = "Invalid input or the appointment is not scheduled")
    @APIResponse(responseCode = "401", description = "No user authentication provided via session cookie")
    @APIResponse(responseCode = "403", description = "User does not have permission to cancel this appointment")
    @APIResponse(responseCode = "404", description = "The issue or appointment does not exist")
    void cancelAppointment(
        @Parameter(description = "ID of the issue", required = true)
        @PathParam("issueId") @NotNull UUID issueId,
        @Parameter(description = "ID of the appointment", required = true)
        @PathParam("appointmentId") @NotNull UUID appointmentId,
        @RequestBody(required = true) @Valid @NotNull AppointmentCancellationJson cancellation);

}
