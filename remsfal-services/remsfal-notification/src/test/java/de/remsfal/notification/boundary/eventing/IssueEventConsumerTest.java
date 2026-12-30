package de.remsfal.notification.boundary.eventing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;

import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.eclipse.microprofile.reactive.messaging.Message;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.Test;

import de.remsfal.core.json.ContractorJson;
import de.remsfal.core.json.ImmutableContractorJson;
import de.remsfal.core.json.ImmutableUserJson;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.eventing.IssueEventJson;
import de.remsfal.core.json.eventing.ImmutableIssueEventJson;
import de.remsfal.core.json.project.ProjectJson;
import de.remsfal.core.json.project.ImmutableProjectJson;
import de.remsfal.core.json.project.ImmutableRentalUnitNodeDataJson;
import de.remsfal.core.json.ticketing.ImmutableIssueJson;
import de.remsfal.core.json.ticketing.ImmutableQuotationRequestJson;
import de.remsfal.core.json.ticketing.IssueJson;
import de.remsfal.core.model.RentalUnitModel.UnitType;
import de.remsfal.core.model.ticketing.IssueModel.IssueStatus;
import de.remsfal.core.model.ticketing.IssueModel.IssueType;
import de.remsfal.core.json.notification.ImmutableEmailSettingsJson;
import de.remsfal.notification.control.EmailSettingsController;
import de.remsfal.notification.control.MailingController;
import de.remsfal.test.kafka.AbstractKafkaTest;
import io.quarkus.kafka.client.serialization.ObjectMapperSerde;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.mockito.InjectSpy;
import io.quarkus.test.kafka.KafkaCompanionResource;
import io.vertx.ext.mail.MailMessage;
import jakarta.inject.Inject;

@QuarkusTest
@QuarkusTestResource(KafkaCompanionResource.class)
class IssueEventConsumerTest extends AbstractKafkaTest {

    @InjectSpy
    MailingController mailingController;

    @Inject
    IssueEventConsumer consumer;

    @Inject
    EmailSettingsController emailSettingsController;

    @Inject
    MockMailbox mailbox;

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

    @Test
    void testConsumeQuotationRequestCreated_SendsToContractor() {
        mailbox.clear();
        ContractorJson contractor = ImmutableContractorJson.builder()
            .id(UUID.randomUUID())
            .organizationId(UUID.randomUUID())
            .name("Quotation Contractor GmbH")
            .email("quotation-contractor@example.com")
            .build();

        UserJson manager = ImmutableUserJson.builder()
            .id(UUID.randomUUID())
            .email("manager@example.com")
            .firstName("Test")
            .lastName("Manager")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(UUID.randomUUID())
            .title("Broken heating")
            .description("Internal description")
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.QUOTATION_REQUEST_CREATED)
            .issueId(issueId)
            .issue(issue)
            .project(ImmutableProjectJson.builder().id(issue.getProjectId()).title("Test Project").build())
            .actingUser(manager)
            .initiator(manager)
            .contractor(contractor)
            .quotationRequest(ImmutableQuotationRequestJson.builder()
                .scopeOfWork("Replace the radiator")
                .build())
            .build();

        consumer.consumeIssueEvent(Message.of(event)).toCompletableFuture().join();

        verify(mailingController).sendQuotationRequestCreatedEmail(
            any(IssueEventJson.class),
            argThat(recipient -> "quotation-contractor@example.com".equals(recipient.getEmail())),
            eq(Locale.GERMAN));
        List<MailMessage> sent = mailbox.getMailMessagesSentTo("quotation-contractor@example.com");
        assertEquals(1, sent.size());
        assertEquals("Neue Angebotsanfrage: Broken heating", sent.get(0).getSubject());
        String html = sent.get(0).getHtml();
        assertTrue(html.contains("Quotation Contractor GmbH"));
        assertTrue(html.contains("Replace the radiator"));
        assertTrue(html.contains("manager@example.com"));
        assertTrue(html.contains("/contractor/orders/" + issueId));
        assertFalse(html.contains("Internal description"));
    }

    @Test
    void testConsumeOrderPlaced_SendsToContractorWithoutOrderLink() {
        mailbox.clear();
        ContractorJson contractor = ImmutableContractorJson.builder()
            .id(UUID.randomUUID())
            .name("Address Book Contractor")
            .contactPerson("Erika Musterfrau")
            .email("order-contractor@example.com")
            .build();

        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(UUID.randomUUID())
            .title("Leaking pipe")
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventJson.IssueEventType.ORDER_PLACED)
            .issueId(issueId)
            .issue(issue)
            .rentalUnit(ImmutableRentalUnitNodeDataJson.builder()
                .type(UnitType.APARTMENT)
                .title("Apartment 7")
                .build())
            .contractor(contractor)
            .build();

        consumer.consumeIssueEvent(Message.of(event)).toCompletableFuture().join();

        verify(mailingController).sendOrderPlacedEmail(
            any(IssueEventJson.class),
            argThat(recipient -> "order-contractor@example.com".equals(recipient.getEmail())),
            eq(Locale.GERMAN));
        List<MailMessage> sent = mailbox.getMailMessagesSentTo("order-contractor@example.com");
        assertEquals(1, sent.size());
        assertEquals("Neuer Auftrag erteilt: Leaking pipe", sent.get(0).getSubject());
        String html = sent.get(0).getHtml();
        assertTrue(html.contains("Erika Musterfrau"));
        assertTrue(html.contains("Apartment 7"));
        assertFalse(html.contains("/contractor/orders/"));
    }

    private static Stream<Arguments> contractorsWithoutEmail() {
        ContractorJson withoutEmail = ImmutableContractorJson.builder()
            .id(UUID.randomUUID())
            .name("No Email Contractor")
            .build();
        ContractorJson blankEmail = ImmutableContractorJson.builder()
            .id(UUID.randomUUID())
            .name("Blank Email Contractor")
            .email(" ")
            .build();
        return Stream.of(
            Arguments.of(IssueEventJson.IssueEventType.QUOTATION_REQUEST_CREATED, null),
            Arguments.of(IssueEventJson.IssueEventType.ORDER_PLACED, withoutEmail),
            Arguments.of(IssueEventJson.IssueEventType.QUOTATION_REQUEST_CREATED, blankEmail)
        );
    }

    @ParameterizedTest
    @MethodSource("contractorsWithoutEmail")
    void testConsumeOrderManagementEvent_SkipsContractorWithoutEmail(final IssueEventJson.IssueEventType type,
        final ContractorJson contractor) {
        UUID issueId = UUID.randomUUID();
        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(UUID.randomUUID())
            .title("Issue without contractor email")
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(type)
            .issueId(issueId)
            .issue(issue)
            .contractor(contractor)
            .build();

        consumer.consumeIssueEvent(Message.of(event)).toCompletableFuture().join();

        verify(mailingController, never()).sendQuotationRequestCreatedEmail(any(), any(), any());
        verify(mailingController, never()).sendOrderPlacedEmail(any(), any(), any());
    }
}
