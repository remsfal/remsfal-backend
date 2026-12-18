package de.remsfal.notification.boundary.eventing;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.eclipse.microprofile.reactive.messaging.Message;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import de.remsfal.core.json.ImmutableUserJson;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.eventing.ImmutableIssueEventJson;
import de.remsfal.core.json.eventing.IssueEventJson;
import de.remsfal.core.json.eventing.IssueEventJson.IssueEventType;
import de.remsfal.core.json.ticketing.ImmutableIssueJson;
import de.remsfal.core.json.ticketing.ImmutableTenantTimelineJson;
import de.remsfal.core.model.UserContext;
import de.remsfal.core.model.ticketing.IssueModel.IssueStatus;
import de.remsfal.core.model.ticketing.MessagePurpose;
import de.remsfal.notification.control.EmailSettingsController;
import de.remsfal.notification.control.MailingController;
import io.smallrye.mutiny.Uni;

class TenantClosureNotificationTest {

    private final IssueEventConsumer consumer = new IssueEventConsumer();
    private final MailingController mailing = mock(MailingController.class);
    private final EmailSettingsController settings = mock(EmailSettingsController.class);
    private final UserJson assignee = ImmutableUserJson.builder()
        .id(UUID.randomUUID()).email("assignee@example.com").build();
    private final UserJson tenant = ImmutableUserJson.builder()
        .id(UUID.randomUUID()).email("tenant@example.com").build();

    @BeforeEach
    void setUp() {
        consumer.logger = Logger.getLogger(IssueEventConsumer.class);
        consumer.mailingController = mailing;
        consumer.emailSettingsController = settings;
        when(settings.isEnabled(assignee.getId(), IssueEventType.ISSUE_UPDATED)).thenReturn(true);
        when(mailing.sendIssueUpdatedEmail(any(), any())).thenReturn(Uni.createFrom().voidItem());
    }

    @Test
    void tenantClosingAnIssueNotifiesTheAssignee() {
        final IssueEventJson event = event(UserContext.TENANT, MessagePurpose.STATUS_CHANGED, "CLOSED");

        consume(event);

        verify(mailing).sendIssueUpdatedEmail(event, assignee);
        verify(mailing, never()).sendIssueUpdatedEmail(event, tenant);
        verify(settings).isEnabled(assignee.getId(), IssueEventType.ISSUE_UPDATED);
    }

    @Test
    void tenantClosingAnUnassignedIssueSendsNoEmail() {
        final IssueEventJson event = event(UserContext.TENANT, MessagePurpose.STATUS_CHANGED, "CLOSED");

        consume(ImmutableIssueEventJson.copyOf(event).withAssignee(null));

        verifyNoInteractions(mailing);
    }

    @Test
    void disabledUpdateNotificationsAreRespected() {
        when(settings.isEnabled(assignee.getId(), IssueEventType.ISSUE_UPDATED)).thenReturn(false);

        consume(event(UserContext.TENANT, MessagePurpose.STATUS_CHANGED, "CLOSED"));

        verify(mailing, never()).sendIssueUpdatedEmail(any(), any());
    }

    @Test
    void otherTimelineEventsDoNotTriggerClosureNotifications() {
        consume(event(UserContext.MANAGER, MessagePurpose.STATUS_CHANGED, "CLOSED"));
        consume(event(UserContext.TENANT, MessagePurpose.STATUS_CHANGED, "OPEN"));
        consume(event(UserContext.TENANT, MessagePurpose.ISSUE_CREATED, "CLOSED"));
        consume(event(UserContext.TENANT, MessagePurpose.STATUS_CHANGED, "CLOSED", IssueStatus.OPEN));
        consume(ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.TIMELINE_ENTRY_CREATED).issueId(UUID.randomUUID()).build());
        consume(ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.TIMELINE_ENTRY_CREATED).issueId(UUID.randomUUID())
            .timelineEntry(ImmutableTenantTimelineJson.builder().senderRole(UserContext.TENANT)
                .purpose(MessagePurpose.STATUS_CHANGED).message("CLOSED").build()).build());

        verify(mailing, never()).sendIssueUpdatedEmail(any(), any());
    }

    private void consume(final IssueEventJson event) {
        consumer.consumeIssueEvent(Message.of(event)).toCompletableFuture().join();
    }

    private IssueEventJson event(final UserContext role, final MessagePurpose purpose, final String message) {
        return event(role, purpose, message, IssueStatus.CLOSED);
    }

    private IssueEventJson event(final UserContext role, final MessagePurpose purpose, final String message,
        final IssueStatus status) {
        final UUID issueId = UUID.randomUUID();
        return ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.TIMELINE_ENTRY_CREATED)
            .issueId(issueId)
            .issue(ImmutableIssueJson.builder().id(issueId).projectId(UUID.randomUUID())
                .title("Issue").status(status).build())
            .assignee(assignee)
            .actingUser(tenant)
            .timelineEntry(ImmutableTenantTimelineJson.builder()
                .senderRole(role).purpose(purpose).message(message).build())
            .build();
    }
}
