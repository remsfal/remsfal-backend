package de.remsfal.notification.control;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import io.opentelemetry.instrumentation.annotations.WithSpan;

import de.remsfal.common.calendar.AppointmentCalendar;
import de.remsfal.core.json.AddressJson;
import de.remsfal.core.json.ContractorJson;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.eventing.IssueEventJson;
import de.remsfal.core.json.organization.OrganizationJson;
import de.remsfal.core.json.project.ProjectJson;
import de.remsfal.core.json.project.RentalUnitNodeDataJson;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.model.ticketing.AppointmentModel;
import de.remsfal.core.model.ticketing.AppointmentModel.AppointmentStatus;
import de.remsfal.core.model.ticketing.TimeSlotModel;
import de.remsfal.notification.control.parameter.StatusColor;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.reactive.ReactiveMailer;
import io.quarkus.qute.Location;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;
import io.smallrye.mutiny.Uni;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@ApplicationScoped
public class MailingController {

    @Inject
    Logger logger;

    @Inject
    ReactiveMailer mailer;

    @ConfigProperty(name = "quarkus.mailer.from")
    String from;

    @ConfigProperty(name = "de.remsfal.frontend.url.base", defaultValue = "https://remsfal.de")
    String frontendBaseUrl;

    @Inject
    @Location("welcome.html")
    Template welcome;

    @Inject
    @Location("new-membership.html")
    Template newMembership;

    @Inject
    @Location("new-employment.html")
    Template newEmployment;

    @Inject
    @Location("additional-email-verification.html")
    Template additionalEmailVerification;

    @Inject
    @Location("login-code.html")
    Template loginCode;

    @Inject
    @Location("issue-created.html")
    Template issueCreated;

    @Inject
    @Location("issue-updated.html")
    Template issueUpdated;

    @Inject
    @Location("issue-assigned.html")
    Template issueAssigned;

    @Inject
    @Location("quotation-request-created.html")
    Template quotationRequestCreated;

    @Inject
    @Location("order-placed.html")
    Template orderPlaced;

    @Inject
    @Location("appointment.html")
    Template appointment;

    @ConfigProperty(name = "de.remsfal.notification.appointment.time-zone", defaultValue = "Europe/Berlin")
    String appointmentTimeZone;

    public Uni<Void> sendWelcomeEmail(final UserModel recipient, final String link, final Locale locale) {
        logger.infov("Sending welcome email to {0}", recipient.getEmail());
        final TemplateInstance instance = welcome.data("name", recipient.getName()).data("buttonLink", link);
        final String subject = getSubject("welcome", locale);

        String html = setTemplateProperties(instance, locale).render();
        Mail mail = Mail.withHtml(recipient.getEmail(), subject, html);
        return sendWithAlias(mail, "info");
    }

    @WithSpan("MailingController.sendNewMembershipEmail")
    public Uni<Void> sendNewMembershipEmail(final UserModel recipient, final String link, final Locale locale,
        final ProjectJson project) {
        logger.infov("Sending new membership email to {0}", recipient.getEmail());
        final TemplateInstance instance = newMembership.data("name", recipient.getName())
            .data("buttonLink", link)
            .data("projectName", project != null ? project.getTitle() : null);
        final String subject = getSubject("new-membership", locale);

        String html = setTemplateProperties(instance, locale).render();
        Mail mail = Mail.withHtml(recipient.getEmail(), subject, html);
        return sendWithAlias(mail, "info");
    }

    @WithSpan("MailingController.sendNewEmploymentEmail")
    public Uni<Void> sendNewEmploymentEmail(final UserModel recipient, final String link, final Locale locale,
        final OrganizationJson organization) {
        logger.infov("Sending new employment email to {0}", recipient.getEmail());
        final TemplateInstance instance = newEmployment.data("name", recipient.getName())
            .data("buttonLink", link)
            .data("organizationName", organization != null ? organization.getName() : null);
        final String subject = getSubject("new-employment", locale);

        String html = setTemplateProperties(instance, locale).render();
        Mail mail = Mail.withHtml(recipient.getEmail(), subject, html);
        return sendWithAlias(mail, "info");
    }

    @WithSpan("MailingController.sendAdditionalEmailVerificationEmail")
    public Uni<Void> sendAdditionalEmailVerificationEmail(final UserModel recipient,
        final String link, final Locale locale) {
        logger.infov("Sending additional email verification email to {0}", recipient.getEmail());
        final TemplateInstance instance = additionalEmailVerification.data("name", recipient.getName())
            .data("buttonLink", link);
        final String subject = getSubject("additional-email-verification", locale);

        String html = setTemplateProperties(instance, locale).render();
        Mail mail = Mail.withHtml(recipient.getEmail(), subject, html);
        return sendWithAlias(mail, "info");
    }

    @WithSpan("MailingController.sendLoginCodeEmail")
    public Uni<Void> sendLoginCodeEmail(final UserModel recipient, final String code, final Locale locale) {
        // the code is a credential and must never be logged
        logger.infov("Sending login code email to {0}", recipient.getEmail());
        final TemplateInstance instance = loginCode.data("name", recipient.getName())
            .data("code", code);
        final String subject = getSubject("login-code", locale);

        String html = setTemplateProperties(instance, locale).render();
        Mail mail = Mail.withHtml(recipient.getEmail(), subject, html);
        return sendWithAlias(mail, "info");
    }

    private TemplateInstance setTemplateProperties(TemplateInstance template, final Locale locale) {
        ResourceBundle bundle = getBundle(locale);
        for (String key : bundle.keySet()) {
            String value = bundle.getString(key);
            template = template.data(key, value);
        }
        return template;
    }

    private String getSubject(final String template, final Locale locale) {
        ResourceBundle bundle = getBundle(locale);
        return bundle.getString(template + "_subject");
    }

    private static ResourceBundle getBundle(final Locale locale) {
        // without this control a missing messages_de falls back to the JVM default locale
        // (e.g. messages_en on an English host) instead of the German base bundle
        return ResourceBundle.getBundle("i18n.messages", locale,
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_DEFAULT));
    }

    private Uni<Void> sendWithAlias(final Mail mail, final String alias) {
        mail.setFrom(from.replace("@", "+" + alias + "@"));
        return mailer.send(mail);
    }

    // Issue event email methods

    public Uni<Void> sendIssueCreatedEmail(IssueEventJson event, UserJson recipient) {
        logger.infov("Sending issue-created email to {0}", recipient.getEmail());
        TemplateInstance instance = createIssueTemplateInstance(issueCreated, event, recipient);
        String subject = "[Issue Created] " + event.getIssue().getTitle();
        return sendIssueEmail(recipient.getEmail(), subject, instance);
    }

    public Uni<Void> sendIssueUpdatedEmail(IssueEventJson event, UserJson recipient) {
        logger.infov("Sending issue-updated email to {0}", recipient.getEmail());
        TemplateInstance instance = createIssueTemplateInstance(issueUpdated, event, recipient);
        String subject = "[Issue Updated] " + event.getIssue().getTitle();
        return sendIssueEmail(recipient.getEmail(), subject, instance);
    }

    public Uni<Void> sendIssueAssignedEmail(IssueEventJson event, UserJson recipient) {
        logger.infov("Sending issue-assigned email to {0}", recipient.getEmail());
        TemplateInstance instance = createIssueTemplateInstance(issueAssigned, event, recipient);
        String subject = "[Issue Assigned] " + event.getIssue().getTitle();
        return sendIssueEmail(recipient.getEmail(), subject, instance);
    }

    private TemplateInstance createIssueTemplateInstance(Template template, IssueEventJson event, UserJson recipient) {
        String statusName = event.getIssue().getStatus() != null ? event.getIssue().getStatus().name() : "N/A";
        StatusColor statusColor = statusName.equals("N/A") ? null : StatusColor.valueOf(statusName);

        String recipientName = recipient.getName() != null && !recipient.getName().isBlank()
            ? recipient.getName()
            : "User";

        // Use event link if available, otherwise construct a fallback
        String buttonLink = event.getLink();
        if (buttonLink == null && event.getIssue().getProjectId() != null && event.getIssueId() != null) {
            buttonLink = String.format("%s/projects/%s/issueedit/%s",
                frontendBaseUrl, event.getIssue().getProjectId(), event.getIssueId());
        }

        TemplateInstance instance = template
            .data("name", recipientName)
            .data("projectTitle", event.getProject() != null ? event.getProject().getTitle() : "N/A")
            .data("issueTitle", event.getIssue().getTitle())
            .data("issueId", event.getIssueId().toString())
            .data("issueType", event.getIssue().getType() != null ? event.getIssue().getType().name() : "N/A")
            .data("status", statusName)
            .data("ownerName", event.getAssignee() != null ? event.getAssignee().getName() : "N/A")
            .data("ownerEmail", event.getAssignee() != null ? event.getAssignee().getEmail() : "N/A")
            .data("actorName", event.getActingUser() != null ? event.getActingUser().getName() : "N/A")
            .data("actorEmail", event.getActingUser() != null ? event.getActingUser().getEmail() : "N/A")
            .data("reporterName", event.getReporter() != null ? event.getReporter().getName() : "N/A")
            .data("reporterEmail", event.getReporter() != null ? event.getReporter().getEmail() : "N/A")
            .data("buttonLink", buttonLink);
        
        if (statusColor != null) {
            instance = instance
                .data("statusBgColor", statusColor.backgroundColor)
                .data("statusTextColor", statusColor.textColor);
        }
        
        return instance;
    }

    private Uni<Void> sendIssueEmail(String to, String subject, TemplateInstance instance) {
        String html = setTemplateProperties(instance, Locale.ENGLISH).render();
        Mail mail = Mail.withHtml(to, subject, html);
        return sendWithAlias(mail, "issues");
    }

    // Contractor order management email methods

    @WithSpan("MailingController.sendQuotationRequestCreatedEmail")
    public Uni<Void> sendQuotationRequestCreatedEmail(final IssueEventJson event, final ContractorJson recipient,
        final Locale locale) {
        return sendContractorEmail(quotationRequestCreated, "quotation-request-created", event, recipient, locale);
    }

    @WithSpan("MailingController.sendOrderPlacedEmail")
    public Uni<Void> sendOrderPlacedEmail(final IssueEventJson event, final ContractorJson recipient,
        final Locale locale) {
        return sendContractorEmail(orderPlaced, "order-placed", event, recipient, locale);
    }

    private Uni<Void> sendContractorEmail(final Template template, final String templateName,
        final IssueEventJson event, final ContractorJson recipient, final Locale locale) {
        logger.infov("Sending {0} email to contractor {1}", templateName, recipient.getId());
        final String issueTitle = event.getIssue() != null ? event.getIssue().getTitle() : null;
        final TemplateInstance instance = createContractorTemplateInstance(template, event, recipient, issueTitle);
        final String subject = getSubject(templateName, locale) + ": " + issueTitle;
        final String html = setTemplateProperties(instance, locale).render();
        return sendWithAlias(Mail.withHtml(recipient.getEmail(), subject, html), "issues");
    }

    private TemplateInstance createContractorTemplateInstance(final Template template, final IssueEventJson event,
        final ContractorJson recipient, final String issueTitle) {
        final UserJson contact = event.getInitiator() != null ? event.getInitiator() : event.getActingUser();
        final String orderLink = recipient.getOrganizationId() != null
            ? frontendBaseUrl + "/contractor/orders/" + event.getIssueId()
            : null;
        return template
            .data("name", recipient.getContactPerson() != null ? recipient.getContactPerson() : recipient.getName())
            .data("projectTitle", event.getProject() != null ? event.getProject().getTitle() : null)
            .data("issueTitle", issueTitle)
            .data("scopeOfWork", event.getQuotationRequest() != null
                ? event.getQuotationRequest().getScopeOfWork() : null)
            .data("placeOfPerformance", formatLocation(event.getPlaceOfPerformance()))
            .data("rentalUnit", formatRentalUnit(event.getRentalUnit()))
            .data("contactName", contact != null ? contact.getName() : null)
            .data("contactEmail", contact != null ? contact.getEmail() : null)
            .data("showButton", orderLink != null)
            .data("buttonLink", orderLink);
    }

    private static String formatRentalUnit(final RentalUnitNodeDataJson unit) {
        if (unit == null) {
            return null;
        }
        if (unit.getLocation() == null) {
            return unit.getTitle();
        }
        return unit.getTitle() + " (" + unit.getLocation() + ")";
    }

    // Appointment email methods

    /**
     * Sends an email about an appointment coordination event ({@code APPOINTMENT_*}). Scheduled and cancelled
     * appointments carry the iCalendar file as attachment.
     */
    @WithSpan("MailingController.sendAppointmentEmail")
    public Uni<Void> sendAppointmentEmail(final IssueEventJson event, final String recipientEmail,
        final String recipientName, final Locale locale) {
        final AppointmentModel appointmentModel = event.getAppointment();
        final String key = "appointment-" + appointmentModel.getStatus().name().toLowerCase(Locale.ROOT)
            .replace("proposed", "requested");
        logger.infov("Sending {0} email to {1}", key, recipientEmail);
        final ResourceBundle bundle = getBundle(locale);
        final DateTimeFormatter formatter = DateTimeFormatter.ofPattern("EEEE, dd.MM.yyyy HH:mm", locale)
            .withZone(ZoneId.of(appointmentTimeZone));
        final DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("HH:mm", locale)
            .withZone(ZoneId.of(appointmentTimeZone));

        final boolean proposed = appointmentModel.getStatus() == AppointmentStatus.PROPOSED
            || appointmentModel.getStatus() == AppointmentStatus.REJECTED
            || appointmentModel.getStatus() == AppointmentStatus.WITHDRAWN;
        final List<? extends TimeSlotModel> shownSlots;
        if (proposed) {
            shownSlots = appointmentModel.getTimeSlots() != null ? appointmentModel.getTimeSlots() : List.of();
        } else {
            shownSlots = appointmentModel.getSelectedSlot().map(List::of).orElse(List.of());
        }
        final List<String> timeSlots = shownSlots.stream()
            .map(slot -> formatSlot(slot, formatter, timeFormatter))
            .toList();
        final String issueTitle = event.getIssue() != null ? event.getIssue().getTitle() : null;
        final String location = formatLocation(event.getPlaceOfPerformance());

        final TemplateInstance instance = appointment
            .data("name", recipientName != null && !recipientName.isBlank() ? recipientName : recipientEmail)
            .data("appointmentTitle", bundle.getString(key + "_title"))
            .data("appointmentIntroduction", bundle.getString(key + "_introduction"))
            .data("issueTitle", issueTitle)
            .data("projectTitle", event.getProject() != null ? event.getProject().getTitle() : null)
            .data("location", location)
            .data("timeSlotsLabel", bundle.getString(proposed ? "appointment_slots_label" : "appointment_slot_label"))
            .data("timeSlots", timeSlots)
            .data("reason", appointmentModel.getReason())
            .data("buttonLink", frontendBaseUrl);

        final String html = setTemplateProperties(instance, locale).render();
        final String subject = bundle.getString(key + "_subject") + (issueTitle != null ? ": " + issueTitle : "");
        final Mail mail = Mail.withHtml(recipientEmail, subject, html);

        final AppointmentCalendar.EventDetails details = new AppointmentCalendar.EventDetails(
            issueTitle != null ? "Termin: " + issueTitle : "Termin", null, location, frontendBaseUrl, Instant.now());
        if (appointmentModel.getStatus() == AppointmentStatus.SCHEDULED) {
            mail.addAttachment(AppointmentCalendar.fileName(appointmentModel),
                AppointmentCalendar.scheduled(appointmentModel, details), AppointmentCalendar.MEDIA_TYPE.toString());
        } else if (appointmentModel.getStatus() == AppointmentStatus.CANCELLED) {
            mail.addAttachment(AppointmentCalendar.fileName(appointmentModel),
                AppointmentCalendar.cancelled(appointmentModel, details), AppointmentCalendar.MEDIA_TYPE.toString());
        }
        return sendWithAlias(mail, "issues");
    }

    private static String formatSlot(final TimeSlotModel slot, final DateTimeFormatter formatter,
        final DateTimeFormatter timeFormatter) {
        return formatter.format(slot.getStart()) + " - " + timeFormatter.format(slot.getEnd());
    }

    private static String formatLocation(final AddressJson address) {
        if (address == null || address.getStreet() == null) {
            return null;
        }
        if (address.getZip() == null || address.getCity() == null) {
            return address.getAddressLine1();
        }
        return address.getAddressLine1() + ", " + address.getAddressLine2();
    }
}
