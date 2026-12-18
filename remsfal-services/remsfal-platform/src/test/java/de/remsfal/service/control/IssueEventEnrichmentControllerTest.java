package de.remsfal.service.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

import de.remsfal.core.json.ContractorJson;
import de.remsfal.core.json.ImmutableContractorJson;
import de.remsfal.core.json.ImmutableUserJson;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.json.eventing.IssueEventJson;
import de.remsfal.core.json.eventing.IssueEventJson.IssueEventType;
import de.remsfal.core.json.eventing.ImmutableIssueEventJson;
import de.remsfal.core.json.project.ImmutableProjectJson;
import de.remsfal.core.json.project.ImmutableRentalAgreementJson;
import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableAppointmentJson;
import de.remsfal.core.json.ticketing.ImmutableIssueJson;
import de.remsfal.core.model.ticketing.AppointmentModel.AppointmentStatus;
import de.remsfal.core.json.ticketing.IssueJson;
import de.remsfal.core.model.RentalUnitModel.UnitType;
import de.remsfal.core.model.ticketing.IssueModel.IssueStatus;
import de.remsfal.core.model.ticketing.IssueModel.IssueType;
import de.remsfal.service.entity.dao.ApartmentRepository;
import de.remsfal.service.entity.dao.BuildingRepository;
import de.remsfal.service.entity.dao.CommercialRepository;
import de.remsfal.service.entity.dao.ContractorRepository;
import de.remsfal.service.entity.dao.PropertyRepository;
import de.remsfal.service.entity.dao.ProjectRepository;
import de.remsfal.service.entity.dao.RentalAgreementRepository;
import de.remsfal.service.entity.dao.SiteRepository;
import de.remsfal.service.entity.dao.StorageRepository;
import de.remsfal.service.entity.dao.UserRepository;
import de.remsfal.service.entity.dto.AddressEntity;
import de.remsfal.service.entity.dto.ApartmentEntity;
import de.remsfal.service.entity.dto.BuildingEntity;
import de.remsfal.service.entity.dto.CommercialEntity;
import de.remsfal.service.entity.dto.ContractorEntity;
import de.remsfal.service.entity.dto.PropertyEntity;
import de.remsfal.service.entity.dto.ProjectEntity;
import de.remsfal.service.entity.dto.ProjectMembershipEntity;
import de.remsfal.service.entity.dto.RentalAgreementEntity;
import de.remsfal.service.entity.dto.SiteEntity;
import de.remsfal.service.entity.dto.StorageEntity;
import de.remsfal.service.entity.dto.UserEntity;
import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

import java.time.LocalDate;

@QuarkusTest
class IssueEventEnrichmentControllerTest {

    @InjectMock
    UserRepository userRepository;

    @InjectMock
    ProjectRepository projectRepository;

    @InjectMock
    ContractorRepository contractorRepository;

    @InjectMock
    RentalAgreementRepository rentalAgreementRepository;

    @InjectMock
    ApartmentRepository apartmentRepository;

    @InjectMock
    BuildingRepository buildingRepository;

    @InjectMock
    SiteRepository siteRepository;

    @InjectMock
    PropertyRepository propertyRepository;

    @InjectMock
    StorageRepository storageRepository;

    @InjectMock
    CommercialRepository commercialRepository;

    @Inject
    IssueEventEnrichmentController controller;

    @Inject
    @ConfigProperty(name = "de.remsfal.frontend.url.base")
    String frontendBaseUrl;

    @Test
    void enrich_enrichesAssigneeDetailsAndBuildsLink() {
        UUID issueId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID assigneeId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID reporterId = UUID.randomUUID();
        UUID tenancyId = UUID.randomUUID();
        Set<UUID> blockedBy = Set.of(UUID.randomUUID());
        Set<UUID> relatedTo = Set.of(UUID.randomUUID());
        Set<UUID> duplicateOf = Set.of(UUID.randomUUID());
        Set<UUID> blocks = Set.of(UUID.randomUUID());
        UUID parent = UUID.randomUUID();
        Set<UUID> childOf = Set.of(UUID.randomUUID());
        String projectTitle = "Project title";

        UserEntity assigneeEntity = new UserEntity();
        assigneeEntity.setId(assigneeId);
        assigneeEntity.setEmail("assignee@example.com");
        assigneeEntity.setFirstName("Assignee");
        assigneeEntity.setLastName("Person");

        when(userRepository.findByIdOptional(assigneeId)).thenReturn(Optional.of(assigneeEntity));
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle(projectTitle);
        project.setMembers(Set.of());
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));

        IssueJson issue = ImmutableIssueJson.builder()
            .id(issueId)
            .projectId(projectId)
            .title("Ticket title")
            .type(IssueType.MAINTENANCE)
            .status(IssueStatus.OPEN)
            .reporterId(reporterId)
            .agreementId(tenancyId)
            .assigneeId(assigneeId)
            .description("Fixture broken")
            .blockedBy(blockedBy)
            .relatedTo(relatedTo)
            .duplicateOf(duplicateOf)
            .blocks(blocks)
            .parentIssue(parent)
            .childrenIssues(childOf)
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ISSUE_ASSIGNED)
            .issueId(issueId)
            .issue(issue)
            .actingUser(ImmutableUserJson.builder().id(actorId).email("actor@example.com").build())
            .assignee(ImmutableUserJson.builder().id(assigneeId).build())
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertEquals(frontendBaseUrl + "/projects/" + projectId + "/issueedit/" + issueId, enriched.getLink());
        assertNotNull(enriched.getAssignee());
        assertEquals(assigneeId, enriched.getAssignee().getId());
        assertEquals("assignee@example.com", enriched.getAssignee().getEmail());
        assertEquals("Assignee", enriched.getAssignee().getFirstName());
        assertEquals("Person", enriched.getAssignee().getLastName());
        assertEquals(event.getActingUser(), enriched.getActingUser());
        assertEquals(reporterId, enriched.getIssue().getReporterId());
        assertEquals(tenancyId, enriched.getIssue().getAgreementId());
        assertEquals(assigneeId, enriched.getIssue().getAssigneeId());
        assertEquals("Fixture broken", enriched.getIssue().getDescription());
        assertEquals(blockedBy, enriched.getIssue().getBlockedBy());
        assertEquals(relatedTo, enriched.getIssue().getRelatedTo());
        assertEquals(duplicateOf, enriched.getIssue().getDuplicateOf());
        assertNotNull(enriched.getProject());
        assertEquals(projectId, enriched.getProject().getId());
        assertEquals(projectTitle, enriched.getProject().getTitle());

        verify(userRepository).findByIdOptional(assigneeId);
        verify(projectRepository).findByIdOptional(projectId);
    }

    @Test
    void enrich_assigneeWithoutId_returnsSameAssigneeAndSkipsLookup() {
        UserJson assigneeWithoutId = ImmutableUserJson.builder()
            .email("no-id@example.com")
            .build();

        UUID projectId = UUID.randomUUID();
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle("Assigneeless project");
        project.setMembers(Set.of());
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));

        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .title("Assignee without id")
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ISSUE_UPDATED)
            .issueId(UUID.randomUUID())
            .issue(issue)
            .assignee(assigneeWithoutId)
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertEquals(assigneeWithoutId, enriched.getAssignee());
        verifyNoInteractions(userRepository);
        assertNotNull(enriched.getProject());
        assertEquals(projectId, enriched.getProject().getId());
        assertEquals("Assigneeless project", enriched.getProject().getTitle());
        verify(projectRepository).findByIdOptional(projectId);
    }

    @Test
    void enrich_fallsBackToProvidedProjectWhenNotFound() {
        UUID issueId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.empty());

        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .title("Existing project info")
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ISSUE_UPDATED)
            .issueId(issueId)
            .issue(issue)
            .project(ImmutableProjectJson.builder().id(projectId).title("Provided project").build())
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertNotNull(enriched.getProject());
        assertEquals(projectId, enriched.getProject().getId());
        assertEquals("Provided project", enriched.getProject().getTitle());
        assertEquals(frontendBaseUrl + "/projects/" + projectId + "/issueedit/" + issueId, enriched.getLink());
        verifyNoInteractions(userRepository);
        verify(projectRepository).findByIdOptional(projectId);
    }

    @Test
    void buildIssueLink_returnsBaseUrlWhenIdentifiersMissing() throws Exception {
        IssueEventJson event = mock(IssueEventJson.class);
        when(event.getIssueId()).thenReturn(null);
        when(event.getIssue()).thenReturn(null);

        var buildLink = IssueEventEnrichmentController.class.getDeclaredMethod("buildIssueLink", IssueEventJson.class);
        buildLink.setAccessible(true);
        String link = (String) buildLink.invoke(controller, event);

        assertEquals(frontendBaseUrl, link);
        verifyNoInteractions(userRepository);
        verifyNoInteractions(projectRepository);
    }

    @Test
    void enrich_keepsAssigneeWhenMissingAndBuildsLinkFromConfig() {
        UUID issueId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle("No assignee project");
        project.setMembers(Set.of());
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));
        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .title("No assignee")
            .type(IssueType.TASK)
            .status(IssueStatus.IN_PROGRESS)
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ISSUE_UPDATED)
            .issueId(issueId)
            .issue(issue)
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertNull(enriched.getAssignee());
        assertEquals(frontendBaseUrl + "/projects/" + projectId + "/issueedit/" + issueId, enriched.getLink());
        verifyNoInteractions(userRepository);
        assertNotNull(enriched.getProject());
        assertEquals(projectId, enriched.getProject().getId());
        assertEquals("No assignee project", enriched.getProject().getTitle());
        verify(projectRepository).findByIdOptional(projectId);
    }

    @Test
    void enrich_returnsOriginalAssigneeWhenNotFound() {
        UUID issueId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID assigneeId = UUID.randomUUID();

        when(userRepository.findByIdOptional(assigneeId)).thenReturn(Optional.empty());
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle("Project unknown assignee");
        project.setMembers(Set.of());
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));

        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .title("Unknown assignee")
            .type(IssueType.APPLICATION)
            .status(IssueStatus.PENDING)
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ISSUE_UPDATED)
            .issueId(issueId)
            .issue(issue)
            .assignee(ImmutableUserJson.builder().id(assigneeId).build())
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertNotNull(enriched.getAssignee());
        assertEquals(assigneeId, enriched.getAssignee().getId());
        assertNull(enriched.getAssignee().getEmail());
        verify(userRepository).findByIdOptional(assigneeId);
        assertNotNull(enriched.getProject());
        assertEquals(projectId, enriched.getProject().getId());
        assertEquals("Project unknown assignee", enriched.getProject().getTitle());
        verify(projectRepository).findByIdOptional(projectId);
    }

    @Test
    void enrich_enrichesAllRolesAndPassesThroughRichPayloads() {
        UUID issueId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID senderId = UUID.randomUUID();

        UserEntity senderEntity = new UserEntity();
        senderEntity.setId(senderId);
        senderEntity.setEmail("sender@example.com");
        senderEntity.setFirstName("Sender");
        senderEntity.setLastName("Person");
        when(userRepository.findByIdOptional(senderId)).thenReturn(Optional.of(senderEntity));

        final UUID recipientId = UUID.randomUUID();
        final UserEntity recipient = new UserEntity();
        recipient.setId(recipientId);
        recipient.setEmail("recipient@example.com");
        recipient.setLocale("de");
        final ProjectMembershipEntity membership = new ProjectMembershipEntity();
        membership.setUser(recipient);
        membership.setRole(de.remsfal.core.model.project.ProjectMemberModel.MemberRole.MANAGER);
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle("Chat project");
        project.setMembers(Set.of(membership));
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));

        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .title("Chat issue")
            .build();

        de.remsfal.core.json.ticketing.ChatMessageJson chatMessage =
            de.remsfal.core.json.ticketing.ImmutableChatMessageJson.builder()
                .message("test 1")
                .senderId(senderId)
                .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.CHAT_MESSAGE_CREATED)
            .issueId(issueId)
            .issue(issue)
            .actingUser(ImmutableUserJson.builder().id(senderId).build())
            .assignee(ImmutableUserJson.builder().id(recipientId).build())
            .reporter(ImmutableUserJson.builder().id(UUID.randomUUID()).build())
            .chatMessage(chatMessage)
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertNotNull(enriched.getActingUser());
        assertEquals("sender@example.com", enriched.getActingUser().getEmail());
        assertNotNull(enriched.getChatMessage());
        assertEquals("test 1", enriched.getChatMessage().getMessage());
        assertEquals(1, enriched.getChatRecipients().size());
        assertEquals("recipient@example.com", enriched.getChatRecipients().getFirst().getEmail());
        assertEquals("de", enriched.getChatRecipients().getFirst().getLocale());
        assertEquals(frontendBaseUrl + "/projects/" + projectId + "/issues/" + issueId, enriched.getLink());
        verify(userRepository).findByIdOptional(senderId);
    }

    @Test
    void enrich_enrichesContractorDetails() {
        UUID issueId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID contractorId = UUID.randomUUID();

        ContractorEntity contractorEntity = new ContractorEntity();
        contractorEntity.setId(contractorId);
        contractorEntity.setName("Bauservice GmbH");
        contractorEntity.setEmail("contact@bauservice.example");
        when(contractorRepository.findByIdOptional(contractorId)).thenReturn(Optional.of(contractorEntity));

        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle("Order project");
        project.setMembers(Set.of());
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));

        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .title("Order issue")
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ORDER_PLACED)
            .issueId(issueId)
            .issue(issue)
            .contractor(ImmutableContractorJson.builder().id(contractorId).build())
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertNotNull(enriched.getContractor());
        assertEquals(contractorId, enriched.getContractor().getId());
        assertEquals("Bauservice GmbH", enriched.getContractor().getName());
        assertEquals("contact@bauservice.example", enriched.getContractor().getEmail());
        verify(contractorRepository).findByIdOptional(contractorId);
    }

    @Test
    void enrich_appointmentEvent_keepsOrganizationOfUnlinkedContractorAndPassesAppointment() {
        UUID issueId = UUID.randomUUID();
        UUID contractorId = UUID.randomUUID();
        UUID organizationId = UUID.randomUUID();

        ContractorEntity contractorEntity = new ContractorEntity();
        contractorEntity.setId(contractorId);
        contractorEntity.setName("Bauservice GmbH");
        when(contractorRepository.findByIdOptional(contractorId)).thenReturn(Optional.of(contractorEntity));

        AppointmentJson appointment = ImmutableAppointmentJson.builder()
            .proposalId(UUID.randomUUID())
            .status(AppointmentStatus.PROPOSED)
            .build();
        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.APPOINTMENT_REQUESTED)
            .issueId(issueId)
            .issue(ImmutableIssueJson.builder().title("Heizung defekt").build())
            .contractor(ImmutableContractorJson.builder().id(contractorId).organizationId(organizationId).build())
            .appointment(appointment)
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertEquals("Bauservice GmbH", enriched.getContractor().getName());
        assertEquals(organizationId, enriched.getContractor().getOrganizationId());
        assertEquals(appointment, enriched.getAppointment());
    }

    @Test
    void enrich_contractorWithoutId_returnsSameContractorAndSkipsLookup() {
        ContractorJson contractorWithoutId = ImmutableContractorJson.builder()
            .name("Unknown contractor")
            .build();

        UUID projectId = UUID.randomUUID();
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle("Contractorless project");
        project.setMembers(Set.of());
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));

        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .title("Contractor without id")
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ORDER_PLACED)
            .issueId(UUID.randomUUID())
            .issue(issue)
            .contractor(contractorWithoutId)
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertEquals(contractorWithoutId, enriched.getContractor());
        verifyNoInteractions(contractorRepository);
    }

    @Test
    void enrich_enrichesRentalAgreementDetails() {
        UUID issueId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        UUID agreementId = UUID.randomUUID();
        LocalDate start = LocalDate.of(2023, 1, 1);

        RentalAgreementEntity agreementEntity = new RentalAgreementEntity();
        agreementEntity.setId(agreementId);
        agreementEntity.setStartOfRental(start);
        when(rentalAgreementRepository.findByIdOptional(agreementId)).thenReturn(Optional.of(agreementEntity));

        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle("Tenancy project");
        project.setMembers(Set.of());
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));

        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .agreementId(agreementId)
            .title("Tenancy issue")
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ISSUE_UPDATED)
            .issueId(issueId)
            .issue(issue)
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertNotNull(enriched.getRentalAgreement());
        assertEquals(agreementId, enriched.getRentalAgreement().getId());
        assertEquals(start, enriched.getRentalAgreement().getStartOfRental());
        verify(rentalAgreementRepository).findByIdOptional(agreementId);
    }

    @Test
    void enrich_missingAgreementId_skipsRentalAgreementLookup() {
        UUID projectId = UUID.randomUUID();
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle("No tenancy project");
        project.setMembers(Set.of());
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));

        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .title("No tenancy issue")
            .build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ISSUE_UPDATED)
            .issueId(UUID.randomUUID())
            .issue(issue)
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertNull(enriched.getRentalAgreement());
        verifyNoInteractions(rentalAgreementRepository);
    }

    @Test
    void enrich_fallsBackToProvidedRentalAgreementWhenNotFound() {
        UUID projectId = UUID.randomUUID();
        UUID agreementId = UUID.randomUUID();
        when(rentalAgreementRepository.findByIdOptional(agreementId)).thenReturn(Optional.empty());

        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);
        project.setTitle("Stale agreement project");
        project.setMembers(Set.of());
        when(projectRepository.findByIdOptional(projectId)).thenReturn(Optional.of(project));

        IssueJson issue = ImmutableIssueJson.builder()
            .projectId(projectId)
            .agreementId(agreementId)
            .title("Stale agreement issue")
            .build();

        de.remsfal.core.json.project.RentalAgreementJson providedAgreement =
            ImmutableRentalAgreementJson.builder().id(agreementId).build();

        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.ISSUE_UPDATED)
            .issueId(UUID.randomUUID())
            .issue(issue)
            .rentalAgreement(providedAgreement)
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertEquals(providedAgreement, enriched.getRentalAgreement());
        verify(rentalAgreementRepository).findByIdOptional(agreementId);
    }

    @Test
    void buildIssueLink_withNullEvent_usesFrontendBaseUrl() throws Exception {
        var buildLink = IssueEventEnrichmentController.class.getDeclaredMethod("buildIssueLink", IssueEventJson.class);
        buildLink.setAccessible(true);

        String link = (String) buildLink.invoke(controller, new Object[] { null });

        assertEquals(frontendBaseUrl, link);
        verifyNoInteractions(userRepository);
        verifyNoInteractions(projectRepository);
    }
    @Test
    void enrich_apartment_enrichesRentalUnitAndBuildingAddressAsPlaceOfPerformance() {
        UUID apartmentId = UUID.randomUUID();
        UUID buildingId = UUID.randomUUID();

        ApartmentEntity apartment = new ApartmentEntity();
        apartment.setId(apartmentId);
        apartment.setBuildingId(buildingId);
        apartment.setTitle("Wohnung 3.2");
        apartment.setLocation("3. OG links");
        when(apartmentRepository.findByIdOptional(apartmentId)).thenReturn(Optional.of(apartment));

        BuildingEntity building = new BuildingEntity();
        building.setId(buildingId);
        building.setAddress(address("Hauptstraße 5", "14467", "Potsdam", "Brandenburg"));
        when(buildingRepository.findByIdOptional(buildingId)).thenReturn(Optional.of(building));

        IssueEventJson enriched = controller.enrich(eventForRentalUnit(apartmentId, UnitType.APARTMENT));

        assertNotNull(enriched.getRentalUnit());
        assertEquals(apartmentId, enriched.getRentalUnit().getId());
        assertEquals(UnitType.APARTMENT, enriched.getRentalUnit().getType());
        assertEquals("Wohnung 3.2", enriched.getRentalUnit().getTitle());
        assertEquals("3. OG links", enriched.getRentalUnit().getLocation());
        assertNotNull(enriched.getPlaceOfPerformance());
        assertEquals("Hauptstraße 5", enriched.getPlaceOfPerformance().getStreet());
        assertEquals("14467", enriched.getPlaceOfPerformance().getZip());
        assertEquals("Potsdam", enriched.getPlaceOfPerformance().getCity());
    }

    @Test
    void enrich_site_usesOwnAddressAsPlaceOfPerformance() {
        UUID siteId = UUID.randomUUID();

        SiteEntity site = new SiteEntity();
        site.setId(siteId);
        site.setTitle("Garten");
        site.setAddress(address("Gartenweg 1", "10115", "Berlin", "Berlin"));
        when(siteRepository.findByIdOptional(siteId)).thenReturn(Optional.of(site));

        IssueEventJson enriched = controller.enrich(eventForRentalUnit(siteId, UnitType.SITE));

        assertEquals("Garten", enriched.getRentalUnit().getTitle());
        assertEquals("Gartenweg 1", enriched.getPlaceOfPerformance().getStreet());
        verifyNoInteractions(buildingRepository);
    }

    @Test
    void enrich_missingRentalUnitId_skipsRentalUnitLookup() {
        IssueEventJson event = ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.QUOTATION_REQUEST_CREATED)
            .issueId(UUID.randomUUID())
            .issue(ImmutableIssueJson.builder()
                .projectId(UUID.randomUUID())
                .title("Issue without rental unit")
                .build())
            .build();

        IssueEventJson enriched = controller.enrich(event);

        assertNull(enriched.getRentalUnit());
        assertNull(enriched.getPlaceOfPerformance());
        verifyNoInteractions(apartmentRepository, buildingRepository, siteRepository);
    }

    @Test
    void enrich_property_enrichesRentalUnitWithoutPlaceOfPerformance() {
        UUID propertyId = UUID.randomUUID();

        PropertyEntity property = new PropertyEntity();
        property.setId(propertyId);
        property.setTitle("Hinterhaus");
        when(propertyRepository.findByIdOptional(propertyId)).thenReturn(Optional.of(property));

        IssueEventJson enriched = controller.enrich(eventForRentalUnit(propertyId, UnitType.PROPERTY));

        assertNotNull(enriched.getRentalUnit());
        assertEquals(propertyId, enriched.getRentalUnit().getId());
        assertEquals(UnitType.PROPERTY, enriched.getRentalUnit().getType());
        assertEquals("Hinterhaus", enriched.getRentalUnit().getTitle());
        assertNull(enriched.getPlaceOfPerformance());
        verifyNoInteractions(buildingRepository);
    }

    @Test
    void enrich_storageWithoutBuilding_keepsPlaceOfPerformanceNull() {
        UUID storageId = UUID.randomUUID();

        StorageEntity storage = new StorageEntity();
        storage.setId(storageId);
        storage.setTitle("Keller 7");
        when(storageRepository.findByIdOptional(storageId)).thenReturn(Optional.of(storage));

        IssueEventJson enriched = controller.enrich(eventForRentalUnit(storageId, UnitType.STORAGE));

        assertNotNull(enriched.getRentalUnit());
        assertEquals("Keller 7", enriched.getRentalUnit().getTitle());
        assertNull(enriched.getPlaceOfPerformance());
        verifyNoInteractions(buildingRepository);
    }

    @Test
    void enrich_commercial_usesBuildingAddressAsPlaceOfPerformance() {
        UUID commercialId = UUID.randomUUID();
        UUID buildingId = UUID.randomUUID();

        CommercialEntity commercial = new CommercialEntity();
        commercial.setId(commercialId);
        commercial.setBuildingId(buildingId);
        commercial.setTitle("Ladenfläche");
        when(commercialRepository.findByIdOptional(commercialId)).thenReturn(Optional.of(commercial));

        BuildingEntity building = new BuildingEntity();
        building.setId(buildingId);
        building.setAddress(address("Marktplatz 2", "04109", "Leipzig", "Sachsen"));
        when(buildingRepository.findByIdOptional(buildingId)).thenReturn(Optional.of(building));

        IssueEventJson enriched = controller.enrich(eventForRentalUnit(commercialId, UnitType.COMMERCIAL));

        assertNotNull(enriched.getRentalUnit());
        assertEquals("Ladenfläche", enriched.getRentalUnit().getTitle());
        assertNotNull(enriched.getPlaceOfPerformance());
        assertEquals("Marktplatz 2", enriched.getPlaceOfPerformance().getStreet());
        assertEquals("04109", enriched.getPlaceOfPerformance().getZip());
        assertEquals("Leipzig", enriched.getPlaceOfPerformance().getCity());
    }

    private IssueEventJson eventForRentalUnit(final UUID rentalUnitId, final UnitType rentalUnitType) {
        return ImmutableIssueEventJson.builder()
            .issueEventType(IssueEventType.QUOTATION_REQUEST_CREATED)
            .issueId(UUID.randomUUID())
            .issue(ImmutableIssueJson.builder()
                .projectId(UUID.randomUUID())
                .title("Wasserschaden")
                .rentalUnitId(rentalUnitId)
                .rentalUnitType(rentalUnitType)
                .build())
            .build();
    }

    private AddressEntity address(final String street, final String zip, final String city,
        final String province) {
        AddressEntity address = new AddressEntity();
        address.setStreet(street);
        address.setZip(zip);
        address.setCity(city);
        address.setProvince(province);
        address.setCountry(Locale.GERMANY);
        return address;
    }

}
