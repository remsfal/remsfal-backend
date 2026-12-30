package de.remsfal.notification.boundary;

import io.smallrye.common.annotation.Blocking;

import jakarta.inject.Inject;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import de.remsfal.core.json.ContractorJson;
import de.remsfal.core.json.ImmutableAddressJson;
import de.remsfal.core.json.ImmutableContractorJson;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.eventing.IssueEventJson;
import de.remsfal.core.json.ImmutableUserJson;
import de.remsfal.core.json.eventing.ImmutableIssueEventJson;
import de.remsfal.core.json.organization.ImmutableOrganizationJson;
import de.remsfal.core.json.organization.OrganizationJson;
import de.remsfal.core.json.project.ImmutableProjectJson;
import de.remsfal.core.json.project.ImmutableRentalUnitNodeDataJson;
import de.remsfal.core.json.project.ProjectJson;
import de.remsfal.core.json.ticketing.ImmutableIssueJson;
import de.remsfal.core.json.ticketing.ImmutableQuotationRequestJson;
import de.remsfal.core.json.ticketing.IssueJson;
import de.remsfal.core.model.RentalUnitModel.UnitType;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.model.ticketing.IssueModel.IssueStatus;
import de.remsfal.core.model.ticketing.IssueModel.IssueType;
import de.remsfal.notification.control.MailingController;

import java.util.Locale;
import java.util.UUID;

/**
 * REST endpoint for manual testing of email notifications.
 * Uses mock data with hardcoded values for development environments only.
 * Should not be exposed in production deployments.
 */
@Path("/notification/test")
public class MailingResource {

    private static final String ERROR_SEND_EMAIL = "Failed to send email";
    private static final String TEST_LOGIN_CODE = "12345678";

    @Inject
    MailingController controller;

    @GET
    @Blocking
    public Response sendTestEmails(@QueryParam("to") @NotNull @Email final String to) {
        final UserModel recipient = createMockUserModel(to);

        final ProjectJson project = createMockProject();
        final OrganizationJson organization = createMockOrganization();

        controller.sendWelcomeEmail(recipient, "https://remsfal.de", Locale.ENGLISH).await().indefinitely();
        controller.sendWelcomeEmail(recipient, "https://remsfal.de", Locale.GERMAN).await().indefinitely();
        controller.sendNewMembershipEmail(recipient, "https://remsfal.de", Locale.ENGLISH, project)
            .await().indefinitely();
        controller.sendNewMembershipEmail(recipient, "https://remsfal.de", Locale.GERMAN, project)
            .await().indefinitely();
        controller.sendNewEmploymentEmail(recipient, "https://remsfal.de", Locale.ENGLISH, organization)
            .await().indefinitely();
        controller.sendNewEmploymentEmail(recipient, "https://remsfal.de", Locale.GERMAN, organization)
            .await().indefinitely();
        controller.sendAdditionalEmailVerificationEmail(recipient, "https://remsfal.de", Locale.ENGLISH)
            .await().indefinitely();
        controller.sendAdditionalEmailVerificationEmail(recipient, "https://remsfal.de", Locale.GERMAN)
            .await().indefinitely();
        controller.sendLoginCodeEmail(recipient, TEST_LOGIN_CODE, Locale.ENGLISH).await().indefinitely();
        controller.sendLoginCodeEmail(recipient, TEST_LOGIN_CODE, Locale.GERMAN).await().indefinitely();
        return Response.accepted().build();
    }

    @GET
    @Path("/login-code")
    @Blocking
    public Response testLoginCode(@QueryParam("to") @NotNull @Email final String to) {
        final UserModel recipient = createMockUserModel(to);
        try {
            controller.sendLoginCodeEmail(recipient, TEST_LOGIN_CODE, Locale.ENGLISH).await().indefinitely();
            controller.sendLoginCodeEmail(recipient, TEST_LOGIN_CODE, Locale.GERMAN).await().indefinitely();
            return Response.accepted().entity("Login code email sent successfully").build();
        } catch (Exception e) {
            return Response.serverError().entity(ERROR_SEND_EMAIL).build();
        }
    }

    @GET
    @Path("/new-employment")
    @Blocking
    public Response testNewEmployment(@QueryParam("to") @NotNull @Email final String to) {
        final UserModel recipient = createMockUserModel(to);
        final OrganizationJson organization = createMockOrganization();
        try {
            controller.sendNewEmploymentEmail(recipient, "https://remsfal.de", Locale.ENGLISH, organization)
                .await().indefinitely();
            controller.sendNewEmploymentEmail(recipient, "https://remsfal.de", Locale.GERMAN, organization)
                .await().indefinitely();
            return Response.accepted().entity("New employment email sent successfully").build();
        } catch (Exception e) {
            return Response.serverError().entity(ERROR_SEND_EMAIL).build();
        }
    }

    @GET
    @Path("/additional-email-verification")
    @Blocking
    public Response testAdditionalEmailVerification(@QueryParam("to") @NotNull @Email final String to) {
        final UserModel recipient = createMockUserModel(to);
        try {
            controller.sendAdditionalEmailVerificationEmail(recipient, "https://remsfal.de", Locale.ENGLISH)
                .await().indefinitely();
            controller.sendAdditionalEmailVerificationEmail(recipient, "https://remsfal.de", Locale.GERMAN)
                .await().indefinitely();
            return Response.accepted().entity("Additional email verification email sent successfully").build();
        } catch (Exception e) {
            return Response.serverError().entity(ERROR_SEND_EMAIL).build();
        }
    }

    @GET
    @Path("/issue-assigned")
    @Blocking
    public Response testIssueAssigned(@QueryParam("to") @NotNull @Email final String to) {
        try {
            IssueEventJson event = createMockIssueEvent(IssueEventJson.IssueEventType.ISSUE_ASSIGNED);
            UserJson recipient = createMockRecipient(to);
            controller.sendIssueAssignedEmail(event, recipient).await().indefinitely();
            return Response.accepted().entity("Issue assigned email sent successfully").build();
        } catch (Exception e) {
            return Response.serverError().entity(ERROR_SEND_EMAIL).build();
        }
    }

    @GET
    @Path("/issue-created")
    @Blocking
    public Response testIssueCreated(@QueryParam("to") @NotNull @Email final String to) {
        try {
            IssueEventJson event = createMockIssueEvent(IssueEventJson.IssueEventType.ISSUE_CREATED);
            UserJson recipient = createMockRecipient(to);
            controller.sendIssueCreatedEmail(event, recipient).await().indefinitely();
            return Response.accepted().entity("Issue created email sent successfully").build();
        } catch (Exception e) {
            return Response.serverError().entity(ERROR_SEND_EMAIL).build();
        }
    }

    @GET
    @Path("/issue-updated")
    @Blocking
    public Response testIssueUpdated(@QueryParam("to") @NotNull @Email final String to) {
        try {
            IssueEventJson event = createMockIssueEvent(IssueEventJson.IssueEventType.ISSUE_UPDATED);
            UserJson recipient = createMockRecipient(to);
            controller.sendIssueUpdatedEmail(event, recipient).await().indefinitely();
            return Response.accepted().entity("Issue updated email sent successfully").build();
        } catch (Exception e) {
            return Response.serverError().entity(ERROR_SEND_EMAIL).build();
        }
    }

    @GET
    @Path("/quotation-request-created")
    @Blocking
    public Response testQuotationRequestCreated(@QueryParam("to") @NotNull @Email final String to) {
        try {
            final IssueEventJson event =
                createMockOrderEvent(IssueEventJson.IssueEventType.QUOTATION_REQUEST_CREATED);
            final ContractorJson contractor = createMockContractor(to);
            controller.sendQuotationRequestCreatedEmail(event, contractor, Locale.ENGLISH).await().indefinitely();
            controller.sendQuotationRequestCreatedEmail(event, contractor, Locale.GERMAN).await().indefinitely();
            return Response.accepted().entity("Quotation request created email sent successfully").build();
        } catch (Exception e) {
            return Response.serverError().entity(ERROR_SEND_EMAIL).build();
        }
    }

    @GET
    @Path("/order-placed")
    @Blocking
    public Response testOrderPlaced(@QueryParam("to") @NotNull @Email final String to) {
        try {
            final IssueEventJson event = createMockOrderEvent(IssueEventJson.IssueEventType.ORDER_PLACED);
            final ContractorJson contractor = createMockContractor(to);
            controller.sendOrderPlacedEmail(event, contractor, Locale.ENGLISH).await().indefinitely();
            controller.sendOrderPlacedEmail(event, contractor, Locale.GERMAN).await().indefinitely();
            return Response.accepted().entity("Order placed email sent successfully").build();
        } catch (Exception e) {
            return Response.serverError().entity(ERROR_SEND_EMAIL).build();
        }
    }

    private UserModel createMockUserModel(final String email) {
        return new UserModel() {
            @Override
            public UUID getId() {
                return UUID.randomUUID();
            }

            @Override
            public String getEmail() {
                return email;
            }

            @Override
            public String getName() {
                return "Max Mustermann";
            }

            @Override
            public Boolean isActive() {
                return true;
            }
        };
    }

    private ProjectJson createMockProject() {
        return ImmutableProjectJson.builder()
            .id(UUID.randomUUID())
            .title("Test Project")
            .build();
    }

    private OrganizationJson createMockOrganization() {
        return ImmutableOrganizationJson.builder()
            .id(UUID.randomUUID())
            .name("Test Organization")
            .phone("+491234567890")
            .email("organization@example.com")
            .trade("Property Management")
            .vatIdentificationNumber("DE123456789")
            .build();
    }

    private UserJson createMockRecipient(final String email) {
        return ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email(email)
            .firstName(null)
            .lastName(null)
            .build();
    }

    private IssueEventJson createMockIssueEvent(IssueEventJson.IssueEventType eventType) {
        ProjectJson project = ImmutableProjectJson.builder()
            .id(UUID.fromString("bcf74f9f-5bf1-4fd7-9ba4-2a6cba11e67f"))
            .title("Test Project")
            .build();

        UserJson actor = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("actor@example.com")
            .firstName("Test")
            .lastName("Actor")
            .build();

        UserJson assignee = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("assignee@example.com")
            .firstName("Test")
            .lastName("Owner")
            .build();

        final UUID issueId = UUID.fromString("5505b407-d8a7-41a7-848c-77eff4c9fc81");

        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(project.getId())
            .title("Test Issue Title")
            .type(IssueType.DEFECT)
            .status(IssueStatus.OPEN)
            .reporterId(UUID.randomUUID())
            .agreementId(UUID.randomUUID())
            .assigneeId(assignee.getId())
            .description("Das ist eine Test Issue")
            .build();

        return ImmutableIssueEventJson.builder()
            .issueEventType(eventType)
            .issueId(issueId)
            .issue(issue)
            .project(project)
            .link("https://remsfal.de/projects/bf9f-5bf1-4fd7-9ba4-2a6cb/issueedit/5507-d8a7-41a7-848c-77e81")
            .actingUser(actor)
            .assignee(assignee)
            .build();
    }

    private ContractorJson createMockContractor(final String email) {
        return ImmutableContractorJson.builder()
            .id(UUID.randomUUID())
            .organizationId(UUID.randomUUID())
            .name("Test Contractor GmbH")
            .contactPerson("Max Mustermann")
            .email(email)
            .build();
    }

    private IssueEventJson createMockOrderEvent(final IssueEventJson.IssueEventType eventType) {
        final ImmutableIssueEventJson event = ImmutableIssueEventJson.copyOf(createMockIssueEvent(eventType))
            .withPlaceOfPerformance(ImmutableAddressJson.builder()
                .street("Test Street 1")
                .zip("10115")
                .city("Berlin")
                .province("Berlin")
                .countryCode("DE")
                .build())
            .withRentalUnit(ImmutableRentalUnitNodeDataJson.builder()
                .type(UnitType.APARTMENT)
                .title("Apartment 3")
                .location("second floor left")
                .build());
        if (eventType == IssueEventJson.IssueEventType.QUOTATION_REQUEST_CREATED) {
            return event.withQuotationRequest(ImmutableQuotationRequestJson.builder()
                .scopeOfWork("Replace the radiator in the living room")
                .build());
        }
        return event;
    }
}
