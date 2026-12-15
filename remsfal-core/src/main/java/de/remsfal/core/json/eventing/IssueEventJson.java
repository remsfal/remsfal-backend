package de.remsfal.core.json.eventing;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.immutables.value.Value.Immutable;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.json.AddressJson;
import de.remsfal.core.json.ContractorJson;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.project.ProjectJson;
import de.remsfal.core.json.project.RentalAgreementJson;
import de.remsfal.core.json.project.RentalUnitNodeDataJson;
import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.json.ticketing.ChatMessageJson;
import de.remsfal.core.json.ticketing.IssueJson;
import de.remsfal.core.json.ticketing.OrderPlacementJson;
import de.remsfal.core.json.ticketing.QuotationJson;
import de.remsfal.core.json.ticketing.QuotationRequestJson;
import de.remsfal.core.json.ticketing.TenantTimelineJson;
import jakarta.annotation.Nullable;

/**
 * Enriched issue event schema for Kafka messaging between microservices.
 *
 * This interface defines the public contract for issue events exchanged between:
 * <ul>
 *   <li>ticketing-service: Producer of basic issue events (ISSUE_CREATED, ISSUE_UPDATED,
 *   ISSUE_ASSIGNED, ISSUE_MENTIONED, and the activity events below)</li>
 *   <li>platform-service: Enricher of events (resolves project details and role stubs to full
 *   user profiles)</li>
 *   <li>notification-service / ticketing-service: Consumers of enriched events (send email
 *   notifications, record activity feed entries)</li>
 * </ul>
 */
@Immutable
@ImmutableStyle
@JsonDeserialize(as = ImmutableIssueEventJson.class)
@JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
public interface IssueEventJson extends EventHeaderJson {

    String TOPIC_BASIC = "issue-events-basic";
    String TOPIC_ENRICHED = "issue-events-enriched";

    enum IssueEventType {
        ISSUE_CREATED,
        ISSUE_UPDATED,
        ISSUE_ASSIGNED,
        TIMELINE_ENTRY_CREATED,
        CHAT_MESSAGE_CREATED,
        CHAT_VIEWED,
        QUOTATION_REQUEST_CREATED,
        QUOTATION_REQUEST_STATUS_CHANGED,
        QUOTATION_CREATED,
        ORDER_PLACED,
        ORDER_PLACEMENT_STATUS_CHANGED,
        APPOINTMENT_REQUESTED,
        APPOINTMENT_SCHEDULED,
        APPOINTMENT_REJECTED,
        APPOINTMENT_CANCELLED,
        APPOINTMENT_WITHDRAWN
    }

    IssueEventType getIssueEventType();

    UUID getIssueId();

    /**
     * The full issue data as stored in the issue table. Attachments are always {@code null}
     * here, consistent with {@link IssueJson#valueOf} which never populates them.
     */
    @Nullable
    IssueJson getIssue();

    /**
     * Optional enriched project details. When present, provides the project title and metadata
     * to avoid additional database queries.
     */
    @Nullable
    ProjectJson getProject();

    /**
     * Optional enriched rental agreement details. When present (i.e. the issue is linked to a
     * tenancy via {@code issue.getAgreementId()}), provides the agreement's tenants and rent
     * data to avoid additional database queries.
     */
    @Nullable
    RentalAgreementJson getRentalAgreement();

    /**
     * Optional enriched rental unit details. When present (i.e. the issue refers to a rental
     * unit via {@code issue.getRentalUnitId()}), provides the unit's title and location.
     */
    @Nullable
    RentalUnitNodeDataJson getRentalUnit();

    /**
     * Optional enriched address of the building or site the issue's rental unit belongs to.
     */
    @Nullable
    AddressJson getPlaceOfPerformance();

    /**
     * Frontend link to the issue detail/edit view.
     * Should be populated by the enricher service to enable direct access from email notifications.
     * If null, a fallback link should be constructed using the issue's projectId and issueId.
     */
    @Nullable
    String getLink();

    /**
     * Target user for owner assignment events. Also carried on every event as the issue's
     * current assignee ({@code issue.getAssigneeId()}).
     */
    @Nullable
    UserJson getAssignee();

    /**
     * The user who reported the issue ({@code issue.getReporterId()}). Carried on every event
     * since the issue is always embedded.
     */
    @Nullable
    UserJson getReporter();

    /**
     * The platform-side (manager) user who initiated a quotation request or order placement.
     */
    @Nullable
    UserJson getInitiator();

    /**
     * The contractor that is involved in this order management.
     */
    @Nullable
    ContractorJson getContractor();

    /**
     * The contractor-side user who confirmed or rejected an order placement.
     */
    @Nullable
    UserJson getConfirmor();

    /**
     * The contractor-side user who submitted a quotation.
     */
    @Nullable
    UserJson getOfferer();

    /**
     * The chat message that was created. Set only for {@link IssueEventType#CHAT_MESSAGE_CREATED}.
     */
    @Nullable
    ChatMessageJson getChatMessage();

    List<UserJson> getChatRecipients();

    @Nullable
    Instant getChatViewedAt();

    @Nullable
    Instant getChatReadThrough();

    /**
     * The tenant timeline entry that was created. Set only for
     * {@link IssueEventType#TIMELINE_ENTRY_CREATED}.
     */
    @Nullable
    TenantTimelineJson getTimelineEntry();

    /**
     * The quotation request this event relates to. Set for
     * {@link IssueEventType#QUOTATION_REQUEST_CREATED} and
     * {@link IssueEventType#QUOTATION_REQUEST_STATUS_CHANGED}.
     */
    @Nullable
    QuotationRequestJson getQuotationRequest();

    /**
     * The quotation that was submitted. Set only for {@link IssueEventType#QUOTATION_CREATED}.
     */
    @Nullable
    QuotationJson getQuotation();

    /**
     * The order placement this event relates to. Set for {@link IssueEventType#ORDER_PLACED} and
     * {@link IssueEventType#ORDER_PLACEMENT_STATUS_CHANGED}.
     */
    @Nullable
    OrderPlacementJson getOrderPlacement();

    /**
     * The appointment coordination this event relates to. Set for {@link IssueEventType#APPOINTMENT_REQUESTED},
     * {@link IssueEventType#APPOINTMENT_SCHEDULED}, {@link IssueEventType#APPOINTMENT_REJECTED},
     * {@link IssueEventType#APPOINTMENT_CANCELLED} and {@link IssueEventType#APPOINTMENT_WITHDRAWN}.
     */
    @Nullable
    AppointmentJson getAppointment();
}
