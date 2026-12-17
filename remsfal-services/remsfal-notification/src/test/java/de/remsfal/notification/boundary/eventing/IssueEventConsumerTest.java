package de.remsfal.notification.boundary.eventing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.Test;

import de.remsfal.core.json.ImmutableUserJson;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.eventing.IssueEventJson;
import de.remsfal.core.json.eventing.ImmutableIssueEventJson;
import de.remsfal.core.json.project.ProjectJson;
import de.remsfal.core.json.project.ImmutableProjectJson;
import de.remsfal.core.json.ticketing.ImmutableChatMessageJson;
import de.remsfal.core.json.ticketing.ImmutableIssueJson;
import io.quarkus.mailer.MockMailbox;
import io.smallrye.mutiny.Uni;
import de.remsfal.core.json.ticketing.IssueJson;
import de.remsfal.core.model.ticketing.IssueModel.IssueStatus;
import de.remsfal.core.model.ticketing.IssueModel.IssueType;
import de.remsfal.core.json.notification.ImmutableEmailSettingsJson;
import de.remsfal.notification.control.ChatNotificationController;
import de.remsfal.notification.control.EmailSettingsController;
import de.remsfal.notification.control.MailingController;
import de.remsfal.test.kafka.AbstractKafkaTest;
import io.quarkus.kafka.client.serialization.ObjectMapperSerde;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.mockito.InjectSpy;
import io.quarkus.test.kafka.KafkaCompanionResource;
import jakarta.inject.Inject;

@QuarkusTest
@QuarkusTestResource(KafkaCompanionResource.class)
class IssueEventConsumerTest extends AbstractKafkaTest {

    @Inject
    MockMailbox mailbox;

    @Inject
    ChatNotificationController chatNotifications;

    @Test
    void chatMessagesAreBundledAndSkipAuthorActiveReadersAndOptOuts() {
        final UserJson author = chatUser("author", "en");
        final UserJson german = chatUser("german", "de");
        final UserJson english = chatUser("english", "en");
        final UserJson optedOut = chatUser("opt-out", "en");
        final UserJson active = chatUser("active", "en");
        final UserJson read = chatUser("read", "en");
        final UUID issueId = UUID.randomUUID();
        final String link = "http://localhost:5173/projects/" + UUID.randomUUID() + "/issues/" + issueId;
        final Instant sentAt = Instant.now();
        final Instant flushAt = sentAt.plus(Duration.ofMinutes(6));
        final var first = ImmutableChatMessageJson.builder()
            .messageId(UUID.randomUUID()).createdAt(sentAt).senderName("Anna Schmidt").message("test 1").build();
        final var second = first.withMessageId(UUID.randomUUID()).withCreatedAt(sentAt.plusSeconds(1))
            .withMessage("test 2 <b>text</b>");
        final ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.CHAT_MESSAGE_CREATED)
            .issueId(issueId).actingUser(author).link(link)
            .addChatRecipients(author, german, english, optedOut, active, read)
            .chatMessage(first)
            .build();

        emailSettingsController.updateSettings(optedOut.getId(),
            ImmutableEmailSettingsJson.builder().issueMessageCreated(false).build());
        mailbox.clear();
        consumer.consumeIssueEvent(Message.of(event)).toCompletableFuture().join();
        consumer.consumeIssueEvent(Message.of(event.withChatMessage(second))).toCompletableFuture().join();

        final var view = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.CHAT_VIEWED)
            .issueId(issueId).actingUser(read)
            .chatViewedAt(sentAt.plusSeconds(5)).chatReadThrough(second.getCreatedAt()).build();
        consumer.consumeIssueEvent(Message.of(view)).toCompletableFuture().join();
        consumer.consumeIssueEvent(Message.of(view.withActingUser(active)
            .withChatViewedAt(flushAt.minusSeconds(5)).withChatReadThrough(null))).toCompletableFuture().join();
        assertEquals(0, mailbox.getTotalMessagesSent());
        chatNotifications.flushAt(flushAt).await().atMost(Duration.ofSeconds(10));

        assertEquals(2, mailbox.getTotalMessagesSent());
        final var germanMail = mailbox.getMessagesSentTo(german.getEmail()).getFirst();
        assertEquals("Neue Chatnachricht", germanMail.getSubject());
        assertTrue(germanMail.getHtml().contains("Anna Schmidt"));
        assertTrue(germanMail.getHtml().contains("test 1"));
        assertTrue(germanMail.getHtml().contains("test 2 &lt;b&gt;text&lt;/b&gt;"));
        assertTrue(germanMail.getHtml().contains(link));
        assertEquals("New chat message", mailbox.getMessagesSentTo(english.getEmail()).getFirst().getSubject());
    }

    @Test
    void chatEmailIncludesOnlyUnreadMessagesAfterRecipientLeavesChat() {
        final UserJson author = chatUser("partial-read-author", "en");
        final UserJson recipient = chatUser("partial-read-recipient", "en");
        final UUID issueId = UUID.randomUUID();
        final Instant sentAt = Instant.now();
        final Instant firstFlush = sentAt.plus(Duration.ofMinutes(6));
        final var first = ImmutableChatMessageJson.builder()
            .messageId(UUID.randomUUID()).createdAt(sentAt).senderName("Anna Schmidt").message("test 1").build();
        final var second = first.withMessageId(UUID.randomUUID()).withCreatedAt(firstFlush.minusSeconds(5))
            .withMessage("test 2");
        final var created = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.CHAT_MESSAGE_CREATED)
            .issueId(issueId).actingUser(author).link("http://localhost:5173/issues/" + issueId)
            .addChatRecipients(recipient).chatMessage(first).build();
        final var viewed = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.CHAT_VIEWED)
            .issueId(issueId).actingUser(recipient)
            .chatViewedAt(firstFlush.minusSeconds(10)).chatReadThrough(first.getCreatedAt()).build();

        mailbox.clear();
        consumer.consumeIssueEvent(Message.of(created)).toCompletableFuture().join();
        consumer.consumeIssueEvent(Message.of(viewed)).toCompletableFuture().join();
        consumer.consumeIssueEvent(Message.of(viewed.withChatViewedAt(firstFlush.minusSeconds(9))
            .withChatReadThrough(null))).toCompletableFuture().join();
        consumer.consumeIssueEvent(Message.of(created.withChatMessage(second))).toCompletableFuture().join();

        chatNotifications.flushAt(sentAt.plusSeconds(30)).await().atMost(Duration.ofSeconds(10));
        assertEquals(0, mailbox.getTotalMessagesSent());

        chatNotifications.flushAt(firstFlush).await().atMost(Duration.ofSeconds(10));
        assertEquals(0, mailbox.getTotalMessagesSent());

        chatNotifications.flushAt(firstFlush.plusSeconds(35)).await().atMost(Duration.ofSeconds(10));
        final var emails = mailbox.getMessagesSentTo(recipient.getEmail());
        assertEquals(1, emails.size());
        assertFalse(emails.getFirst().getHtml().contains("test 1"));
        assertTrue(emails.getFirst().getHtml().contains("test 2"));
    }

    @Test
    void chatEmailRetriesFailedDeliveryWithoutBlockingAnotherRecipient() {
        final UserJson author = chatUser("retry-author", "en");
        final UserJson delayed = chatUser("retry-recipient", "en");
        final UserJson other = chatUser("other-recipient", "en");
        final UUID issueId = UUID.randomUUID();
        final Instant sentAt = Instant.now();
        final var message = ImmutableChatMessageJson.builder()
            .messageId(UUID.randomUUID()).createdAt(sentAt).senderName("Anna Schmidt").message("test 3").build();
        final var event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.CHAT_MESSAGE_CREATED)
            .issueId(issueId).actingUser(author).link("http://localhost:5173/issues/" + issueId)
            .addChatRecipients(delayed, other).chatMessage(message).build();
        final CompletableFuture<Void> firstAttempt = new CompletableFuture<>();
        final Uni<Void> failure = Uni.createFrom().failure(new IllegalStateException("Temporary SMTP failure"));
        doReturn(Uni.createFrom().completionStage(firstAttempt), failure, Uni.createFrom().voidItem())
            .when(mailingController).sendChatMessageEmail(any(), any(),
                argThat(user -> user.getId().equals(delayed.getId())));

        mailbox.clear();
        consumer.consumeIssueEvent(Message.of(event)).toCompletableFuture().join();
        final var flush = chatNotifications.flushAt(sentAt.plus(Duration.ofMinutes(6))).subscribeAsCompletionStage();
        try {
            Awaitility.await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertEquals(1, mailbox.getMailsSentTo(other.getEmail()).size()));
            assertFalse(flush.isDone());
        } finally {
            firstAttempt.completeExceptionally(new IllegalStateException("Temporary SMTP failure"));
        }

        Uni.createFrom().completionStage(flush).await().atMost(Duration.ofSeconds(25));
        verify(mailingController, times(3))
            .sendChatMessageEmail(any(), any(), argThat(user -> user.getId().equals(delayed.getId())));
    }

    private static UserJson chatUser(final String name, final String language) {
        return ImmutableUserJson.builder()
            .id(UUID.randomUUID()).email(name + "@example.com").locale(language).build();
    }

    @InjectSpy
    MailingController mailingController;

    @Inject
    IssueEventConsumer consumer;

    @Inject
    EmailSettingsController emailSettingsController;

    @Override
    @BeforeEach
    protected void clearAllTopics() {
        companion.registerSerde(ImmutableIssueEventJson.class,
            new ObjectMapperSerde<>(ImmutableIssueEventJson.class));
    }

    @Test
    void testConsumeIssueCreated_SendsToOwnerAndCreator() {
        ProjectJson project = ImmutableProjectJson.builder()
            .id(UUID.randomUUID())
            .title("Test Project")
            .build();

        UserJson assignee = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("assignee@example.com")
            .firstName("Test")
            .lastName("Owner")
            .build();

        UserJson creator = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("creator@example.com")
            .firstName("Test")
            .lastName("Creator")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(project.getId())
            .title("Test Issue")
            .type(IssueType.DEFECT)
            .status(IssueStatus.OPEN)
            .reporterId(UUID.randomUUID())
            .agreementId(UUID.randomUUID())
            .assigneeId(assignee.getId())
            .description("Test description")
            .build();

        ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.ISSUE_CREATED)
            .issueId(issueId)
            .issue(issue)
            .project(project)
            .link("https://remsfal.de/issue/123")
            .actingUser(creator)
            .assignee(assignee)
            .build();

        companion.produce(ImmutableIssueEventJson.class)
            .fromRecords(new ProducerRecord<>(IssueEventJson.TOPIC_ENRICHED, event))
            .awaitCompletion();

        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .untilAsserted(() -> {
                // Verify emails sent to both assignee and creator by checking email addresses
                verify(mailingController, atLeastOnce()).sendIssueCreatedEmail(
                    any(IssueEventJson.class),
                    argThat(user -> "assignee@example.com".equals(user.getEmail())));
                verify(mailingController, atLeastOnce()).sendIssueCreatedEmail(
                    any(IssueEventJson.class),
                    argThat(user -> "creator@example.com".equals(user.getEmail())));
            });
    }

    @Test
    void testConsumeIssueCreated_SendsOnlyToOwnerWhenSameAsCreator() {
        ProjectJson project = ImmutableProjectJson.builder()
            .id(UUID.randomUUID())
            .title("Test Project")
            .build();

        UserJson user = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("user@example.com")
            .firstName("Test")
            .lastName("User")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(project.getId())
            .title("Test Issue")
            .type(IssueType.DEFECT)
            .status(IssueStatus.OPEN)
            .reporterId(UUID.randomUUID())
            .agreementId(UUID.randomUUID())
            .assigneeId(user.getId())
            .description("Test description")
            .build();

        ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.ISSUE_CREATED)
            .issueId(issueId)
            .issue(issue)
            .project(project)
            .link("https://remsfal.de/issue/123")
            .actingUser(user)
            .assignee(user)
            .build();

        companion.produce(ImmutableIssueEventJson.class)
            .fromRecords(new ProducerRecord<>(IssueEventJson.TOPIC_ENRICHED, event))
            .awaitCompletion();

        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .untilAsserted(() -> {
                // Only one email should be sent when assignee = creator
                verify(mailingController, times(1)).sendIssueCreatedEmail(
                    any(IssueEventJson.class),
                    argThat(u -> "user@example.com".equals(u.getEmail())));
            });
    }

    @Test
    void testConsumeIssueUpdated_SendsToOwnerAndUpdater() {
        ProjectJson project = ImmutableProjectJson.builder()
            .id(UUID.randomUUID())
            .title("Test Project")
            .build();

        UserJson assignee = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("assignee@example.com")
            .firstName("Test")
            .lastName("Owner")
            .build();

        UserJson updater = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("updater@example.com")
            .firstName("Test")
            .lastName("Updater")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(project.getId())
            .title("Updated Issue")
            .type(IssueType.TASK)
            .status(IssueStatus.IN_PROGRESS)
            .reporterId(UUID.randomUUID())
            .agreementId(UUID.randomUUID())
            .assigneeId(assignee.getId())
            .description("Updated description")
            .build();

        ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.ISSUE_UPDATED)
            .issueId(issueId)
            .issue(issue)
            .project(project)
            .link("https://remsfal.de/issue/456")
            .actingUser(updater)
            .assignee(assignee)
            .build();

        companion.produce(ImmutableIssueEventJson.class)
            .fromRecords(new ProducerRecord<>(IssueEventJson.TOPIC_ENRICHED, event))
            .awaitCompletion();

        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .untilAsserted(() -> {
                verify(mailingController, atLeastOnce()).sendIssueUpdatedEmail(
                    any(IssueEventJson.class),
                    argThat(user -> "assignee@example.com".equals(user.getEmail())));
                verify(mailingController, atLeastOnce()).sendIssueUpdatedEmail(
                    any(IssueEventJson.class),
                    argThat(user -> "updater@example.com".equals(user.getEmail())));
            });
    }

    @Test
    void testConsumeIssueAssigned_SendsToNewOwnerAndAssigner() {
        ProjectJson project = ImmutableProjectJson.builder()
            .id(UUID.randomUUID())
            .title("Test Project")
            .build();

        UserJson newOwner = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("newassignee@example.com")
            .firstName("New")
            .lastName("Owner")
            .build();

        UserJson assigner = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("assigner@example.com")
            .firstName("Assigner")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(project.getId())
            .title("Assigned Issue")
            .type(IssueType.APPLICATION)
            .status(IssueStatus.OPEN)
            .reporterId(UUID.randomUUID())
            .agreementId(UUID.randomUUID())
            .assigneeId(newOwner.getId())
            .description("Assignment description")
            .build();

        ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.ISSUE_ASSIGNED)
            .issueId(issueId)
            .issue(issue)
            .project(project)
            .link("https://remsfal.de/issue/789")
            .actingUser(assigner)
            .assignee(newOwner)
            .build();

        companion.produce(ImmutableIssueEventJson.class)
            .fromRecords(new ProducerRecord<>(IssueEventJson.TOPIC_ENRICHED, event))
            .awaitCompletion();

        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .untilAsserted(() -> {
                verify(mailingController, atLeastOnce()).sendIssueAssignedEmail(
                    any(IssueEventJson.class),
                    argThat(user -> "newassignee@example.com".equals(user.getEmail())));
                verify(mailingController, atLeastOnce()).sendIssueAssignedEmail(
                    any(IssueEventJson.class),
                    argThat(user -> "assigner@example.com".equals(user.getEmail())));
            });
    }

    @Test
    void testConsumeIssueCreated_HandlesNullOwner() {
        ProjectJson project = ImmutableProjectJson.builder()
            .id(UUID.randomUUID())
            .title("Test Project")
            .build();

        UserJson creator = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("creator@example.com")
            .firstName("Creator")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(project.getId())
            .title("Unassigned Issue")
            .type(IssueType.DEFECT)
            .status(IssueStatus.OPEN)
            .reporterId(UUID.randomUUID())
            .agreementId(UUID.randomUUID())
            .description("No assignee")
            .build();

        ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.ISSUE_CREATED)
            .issueId(issueId)
            .issue(issue)
            .project(project)
            .link("https://remsfal.de/issue/111")
            .actingUser(creator)
            .build();

        companion.produce(ImmutableIssueEventJson.class)
            .fromRecords(new ProducerRecord<>(IssueEventJson.TOPIC_ENRICHED, event))
            .awaitCompletion();

        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .untilAsserted(() -> {
                // Only creator should receive email
                verify(mailingController, atLeastOnce()).sendIssueCreatedEmail(
                    any(IssueEventJson.class),
                    argThat(user -> "creator@example.com".equals(user.getEmail())));
            });
    }

    @Test
    void testConsumeIssueCreated_HandlesNullUser() {
        ProjectJson project = ImmutableProjectJson.builder()
            .id(UUID.randomUUID())
            .title("Test Project")
            .build();

        UserJson assignee = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("assignee@example.com")
            .firstName("Owner")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(project.getId())
            .title("No User Issue")
            .type(IssueType.DEFECT)
            .status(IssueStatus.OPEN)
            .reporterId(UUID.randomUUID())
            .agreementId(UUID.randomUUID())
            .assigneeId(assignee.getId())
            .description("No user")
            .build();

        ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.ISSUE_CREATED)
            .issueId(issueId)
            .issue(issue)
            .project(project)
            .link("https://remsfal.de/issue/222")
            .assignee(assignee)
            .build();

        companion.produce(ImmutableIssueEventJson.class)
            .fromRecords(new ProducerRecord<>(IssueEventJson.TOPIC_ENRICHED, event))
            .awaitCompletion();

        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .untilAsserted(() -> {
                // Only assignee should receive email
                verify(mailingController, times(1)).sendIssueCreatedEmail(
                    any(IssueEventJson.class),
                    argThat(user -> "assignee@example.com".equals(user.getEmail())));
            });
    }

    @Test
    void testConsumeIssueEvent_HandlesException() {
        ProjectJson project = ImmutableProjectJson.builder()
            .id(UUID.randomUUID())
            .title("Test Project")
            .build();

        UserJson assignee = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("assignee@example.com")
            .firstName("Owner")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(project.getId())
            .title("Exception Issue")
            .type(IssueType.DEFECT)
            .status(IssueStatus.OPEN)
            .reporterId(UUID.randomUUID())
            .agreementId(UUID.randomUUID())
            .assigneeId(assignee.getId())
            .description("Will throw exception")
            .build();

        ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.ISSUE_CREATED)
            .issueId(issueId)
            .issue(issue)
            .project(project)
            .link("https://remsfal.de/issue/333")
            .assignee(assignee)
            .build();

        // Make the mailing controller throw an exception
        doThrow(new RuntimeException("Test exception"))
            .when(mailingController)
            .sendIssueCreatedEmail(any(), any());

        companion.produce(ImmutableIssueEventJson.class)
            .fromRecords(new ProducerRecord<>(IssueEventJson.TOPIC_ENRICHED, event))
            .awaitCompletion();

        // The consumer should handle the exception
        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .untilAsserted(() -> {
                verify(mailingController, atLeastOnce()).sendIssueCreatedEmail(any(), any());
            });
    }

    @Test
    void testConsumeIssueUpdated_SkipsRecipientWithDisabledSetting() {
        ProjectJson project = ImmutableProjectJson.builder()
            .id(UUID.randomUUID())
            .title("Test Project")
            .build();

        UserJson assignee = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("muted-assignee@example.com")
            .firstName("Muted")
            .lastName("Owner")
            .build();

        UserJson creator = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("active-creator@example.com")
            .firstName("Active")
            .lastName("Creator")
            .build();

        emailSettingsController.updateSettings(assignee.getId(),
            ImmutableEmailSettingsJson.builder().issueUpdated(false).build());

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(project.getId())
            .title("Muted Issue")
            .type(IssueType.DEFECT)
            .status(IssueStatus.OPEN)
            .reporterId(UUID.randomUUID())
            .agreementId(UUID.randomUUID())
            .assigneeId(assignee.getId())
            .description("Assignee disabled update emails")
            .build();

        ImmutableIssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.ISSUE_UPDATED)
            .issueId(issueId)
            .issue(issue)
            .project(project)
            .link("https://remsfal.de/issue/444")
            .actingUser(creator)
            .assignee(assignee)
            .build();

        companion.produce(ImmutableIssueEventJson.class)
            .fromRecords(new ProducerRecord<>(IssueEventJson.TOPIC_ENRICHED, event))
            .awaitCompletion();

        Awaitility.await()
            .atMost(Duration.ofSeconds(30))
            .untilAsserted(() -> verify(mailingController, atLeastOnce()).sendIssueUpdatedEmail(
                any(IssueEventJson.class),
                argThat(user -> "active-creator@example.com".equals(user.getEmail()))));
        verify(mailingController, never()).sendIssueUpdatedEmail(
            any(IssueEventJson.class),
            argThat(user -> "muted-assignee@example.com".equals(user.getEmail())));
    }

    @ParameterizedTest
    @EnumSource(value = IssueEventJson.IssueEventType.class,
        names = { "ISSUE_CREATED", "ISSUE_UPDATED", "ISSUE_ASSIGNED" })
    void testConsumeIssueEvent_SkipsRecipientsWithoutEmail(final IssueEventJson.IssueEventType type) {
        UserJson assigneeWithoutEmail = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .firstName("No")
            .lastName("Email")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(UUID.randomUUID())
            .title("Issue without recipients")
            .type(IssueType.DEFECT)
            .status(IssueStatus.OPEN)
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(type)
            .issueId(issueId)
            .issue(issue)
            .assignee(assigneeWithoutEmail)
            .build();

        consumer.consumeIssueEvent(Message.of(event)).toCompletableFuture().join();

        verify(mailingController, never()).sendIssueCreatedEmail(any(), any());
        verify(mailingController, never()).sendIssueUpdatedEmail(any(), any());
        verify(mailingController, never()).sendIssueAssignedEmail(any(), any());
    }
}
