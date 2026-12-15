package de.remsfal.notification.boundary.eventing;

import de.remsfal.core.json.ContractorJson;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.eventing.IssueEventJson;
import de.remsfal.core.json.project.TenantJson;
import de.remsfal.notification.control.EmailSettingsController;
import de.remsfal.notification.control.MailingController;
import io.smallrye.common.annotation.Blocking;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.reactive.messaging.Incoming;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.jboss.logging.Logger;

import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletionStage;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Kafka consumer for enriched issue events. Triggers email notifications based on event type.
 */
@ApplicationScoped
public class IssueEventConsumer {

    /**
     * Contractors are address book entries without a language preference, so they are notified in German.
     */
    private static final Locale CONTRACTOR_LOCALE = Locale.GERMAN;

    @Inject
    Logger logger;

    @Inject
    MailingController mailingController;

    @Inject
    EmailSettingsController emailSettingsController;

    @Blocking
    @Incoming(IssueEventJson.TOPIC_ENRICHED)
    public CompletionStage<Void> consumeIssueEvent(Message<IssueEventJson> msg) {
        IssueEventJson event = msg.getPayload();

        logger.infov(
            "Received issue event: type={0}, issueId={1}",
            event.getIssueEventType(),
            event.getIssueId());

        Uni<Void> processUni;
        switch (event.getIssueEventType()) {
            case ISSUE_CREATED:
                processUni = handleIssueCreated(event);
                break;
            case ISSUE_UPDATED:
                processUni = handleIssueUpdated(event);
                break;
            case ISSUE_ASSIGNED:
                processUni = handleIssueAssigned(event);
                break;
            case QUOTATION_REQUEST_CREATED:
                processUni = handleQuotationRequestCreated(event);
                break;
            case ORDER_PLACED:
                processUni = handleOrderPlaced(event);
                break;
            case APPOINTMENT_REQUESTED, APPOINTMENT_WITHDRAWN, APPOINTMENT_CANCELLED:
                processUni = handleAppointment(event, true, false);
                break;
            case APPOINTMENT_SCHEDULED:
                processUni = handleAppointment(event, true, true);
                break;
            case APPOINTMENT_REJECTED:
                processUni = handleAppointment(event, false, true);
                break;
            default:
                logger.warnv("Unhandled issue event type: {0} (issueId={1})",
                    event.getIssueEventType(), event.getIssueId());
                processUni = Uni.createFrom().voidItem();
        }

        return processUni
            .onFailure().invoke(e -> logger.errorv(e, "Failed to process issue event: {0}", event.getIssueId()))
            .onFailure().recoverWithNull()
            .subscribeAsCompletionStage()
            .thenCompose(ignored -> msg.ack());
    }

    private Uni<Void> handleIssueCreated(IssueEventJson event) {
        logger.infov("Handling ISSUE_CREATED for issue: {0}", event.getIssue().getTitle());
        Uni<Void> result = Uni.createFrom().voidItem();
        if (isRecipient(event, event.getAssignee())) {
            result = result.chain(v -> mailingController.sendIssueCreatedEmail(event, event.getAssignee()));
        }
        if (isRecipient(event, event.getActingUser())
            && (event.getAssignee() == null
            || !event.getActingUser().getEmail().equals(event.getAssignee().getEmail()))) {
            result = result.chain(v -> mailingController.sendIssueCreatedEmail(event, event.getActingUser()));
        }
        return result;
    }

    private Uni<Void> handleIssueUpdated(IssueEventJson event) {
        logger.infov("Handling ISSUE_UPDATED for issue: {0}", event.getIssue().getTitle());
        Uni<Void> result = Uni.createFrom().voidItem();
        if (isRecipient(event, event.getAssignee())) {
            result = result.chain(v -> mailingController.sendIssueUpdatedEmail(event, event.getAssignee()));
        }
        if (isRecipient(event, event.getActingUser())
            && (event.getAssignee() == null
            || !event.getActingUser().getEmail().equals(event.getAssignee().getEmail()))) {
            result = result.chain(v -> mailingController.sendIssueUpdatedEmail(event, event.getActingUser()));
        }
        return result;
    }

    private Uni<Void> handleIssueAssigned(IssueEventJson event) {
        logger.infov("Handling ISSUE_ASSIGNED for issue: {0}", event.getIssue().getTitle());
        Uni<Void> result = Uni.createFrom().voidItem();
        if (isRecipient(event, event.getAssignee())) {
            result = result.chain(v -> mailingController.sendIssueAssignedEmail(event, event.getAssignee()));
        }
        if (isRecipient(event, event.getActingUser())
            && (event.getAssignee() == null
            || !event.getActingUser().getEmail().equals(event.getAssignee().getEmail()))) {
            result = result.chain(v -> mailingController.sendIssueAssignedEmail(event, event.getActingUser()));
        }
        return result;
    }

    private Uni<Void> handleQuotationRequestCreated(final IssueEventJson event) {
        if (!isContractorRecipient(event)) {
            return Uni.createFrom().voidItem();
        }
        return mailingController.sendQuotationRequestCreatedEmail(event, event.getContractor(), CONTRACTOR_LOCALE);
    }

    private Uni<Void> handleOrderPlaced(final IssueEventJson event) {
        if (!isContractorRecipient(event)) {
            return Uni.createFrom().voidItem();
        }
        return mailingController.sendOrderPlacedEmail(event, event.getContractor(), CONTRACTOR_LOCALE);
    }

    /**
     * Notifies the tenants of the issue's rental agreement and/or the contractor about an appointment event.
     */
    private Uni<Void> handleAppointment(final IssueEventJson event, final boolean notifyTenants,
        final boolean notifyContractor) {
        logger.infov("Handling {0} for issue: {1}", event.getIssueEventType(), event.getIssueId());
        if (event.getAppointment() == null || event.getAppointment().getStatus() == null) {
            logger.warnv("Skipping appointment event without appointment (issueId={0})", event.getIssueId());
            return Uni.createFrom().voidItem();
        }
        Uni<Void> result = Uni.createFrom().voidItem();
        if (notifyTenants && event.getRentalAgreement() != null && event.getRentalAgreement().getTenants() != null) {
            for (final TenantJson tenant : event.getRentalAgreement().getTenants()) {
                if (tenant.getEmail() != null && !tenant.getEmail().isBlank()
                    && emailSettingsController.isEnabled(tenant.getUserId(), event.getIssueEventType())) {
                    final String name = Stream.of(tenant.getFirstName(), tenant.getLastName())
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(" "));
                    result = result.chain(v -> mailingController.sendAppointmentEmail(event, tenant.getEmail(),
                        name, Locale.GERMAN));
                }
            }
        }
        final ContractorJson contractor = event.getContractor();
        if (notifyContractor && contractor != null && contractor.getEmail() != null
            && !contractor.getEmail().isBlank()) {
            result = result.chain(v -> mailingController.sendAppointmentEmail(event, contractor.getEmail(),
                contractor.getName(), Locale.GERMAN));
        }
        return result;
    }

    /**
     * A user receives the email if an address is known and the user has not disabled this email type.
     */
    private boolean isRecipient(final IssueEventJson event, final UserJson user) {
        return user != null && user.getEmail() != null
            && emailSettingsController.isEnabled(user.getId(), event.getIssueEventType());
    }

    /**
     * A contractor is a project-scoped address book entry and not a user, so no email settings apply.
     */
    private boolean isContractorRecipient(final IssueEventJson event) {
        final ContractorJson contractor = event.getContractor();
        if (contractor == null || contractor.getEmail() == null || contractor.getEmail().isBlank()) {
            logger.infov("Skipping {0} email, contractor has no email address (issueId={1})",
                event.getIssueEventType(), event.getIssueId());
            return false;
        }
        return true;
    }
}
