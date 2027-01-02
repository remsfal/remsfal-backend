package de.remsfal.service.control;

import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.transaction.Transactional;
import jakarta.transaction.Transactional.TxType;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.List;
import java.util.Set;
import java.util.Objects;
import java.util.ArrayList;
import java.util.stream.Collectors;

import org.jboss.logging.Logger;

import de.remsfal.core.json.UserJson;
import de.remsfal.core.model.CustomerModel;
import de.remsfal.core.model.OrganizationEmployeeModel.EmployeeRole;
import de.remsfal.core.model.UserModel;
import de.remsfal.core.model.project.ProjectMemberModel.MemberRole;
import de.remsfal.service.control.event.UserEvent;
import de.remsfal.service.control.event.IdentityRevocationEvent;
import de.remsfal.service.control.exception.AlreadyExistsException;
import de.remsfal.service.control.exception.ProprietorRequiredException;
import de.remsfal.service.entity.dao.AdditionalEmailRepository;
import de.remsfal.service.entity.dao.OrganizationRepository;
import de.remsfal.service.entity.dao.ProjectRepository;
import de.remsfal.service.entity.dao.UserIdentityRepository;
import de.remsfal.service.entity.dao.UserRepository;
import de.remsfal.service.entity.dto.AdditionalEmailEntity;
import de.remsfal.service.entity.dto.UserIdentityEntity.IdentityProvider;
import de.remsfal.service.entity.dto.OrganizationEmployeeEntity;
import de.remsfal.service.entity.dto.OrganizationEntity;
import de.remsfal.service.entity.dto.ProjectEntity;
import de.remsfal.service.entity.dto.UserEntity;
import de.remsfal.service.entity.dto.UserIdentityEntity;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@RequestScoped
public class UserController {
    
    @Inject
    Logger logger;

    @Inject
    UserRepository repository;

    @Inject
    ProjectRepository projectRepository;

    @Inject
    OrganizationRepository organizationRepository;

    @Inject
    OrganizationController organizationController;

    @Inject
    TenantUserLinkController tenantUserLinker;

    @Inject
    AdditionalEmailRepository additionalEmailRepository;

    @Inject
    UserIdentityRepository identityRepository;
    
    @Inject
    AddressController addressController;


    @Inject
    Event<UserEvent> userEvent;

    @Inject
    Event<IdentityRevocationEvent> identityRevocation;

    @Inject
    UserAvatarController avatarController;

    private static final String DEFAULT_LOCALE = "de";
    private static final int ADDITIONAL_EMAIL_VERIFICATION_TOKEN_VALID_HOURS = 24;

    @Transactional
    protected UserModel createUser(final IdentityProvider provider, final String subject, final String email) {
        return createUser(provider, subject, email, true, null);
    }

    /**
     * Creates a new active user for the given identity or reclaims a placeholder user with the same email.
     * A placeholder is only reclaimed if the identity provider has verified the email.
     */
    @Transactional
    protected UserModel createUser(final IdentityProvider provider, final String subject, final String email,
        final boolean emailVerified, final String locale) {
        final String normalizedEmail = email.trim().toLowerCase();
        final String resolvedLocale = locale != null && !locale.isBlank() ? locale : DEFAULT_LOCALE;

        if (additionalEmailRepository.existsByEmail(normalizedEmail)) {
            throw new AlreadyExistsException("Unable to create user");
        }

        final Optional<UserEntity> existingByEmail = repository.findByEmail(normalizedEmail);
        if (existingByEmail.isPresent()) {
            final UserEntity existing = existingByEmail.get();
            if (Boolean.TRUE.equals(existing.isActive()) || !emailVerified) {
                throw new AlreadyExistsException("Unable to create user");
            }
            logger.infov("Reclaiming placeholder user for first login (id={0}, provider={1}, subject={2}, email={3})",
                existing.getId(), provider, subject, normalizedEmail);
            existing.setLocale(resolvedLocale);
            existing.setAuthenticatedAt(LocalDateTime.now());
            final UserEntity reclaimed = repository.mergeAndFlush(existing);
            linkIdentity(reclaimed, provider, subject, normalizedEmail);
            tenantUserLinker.linkTenantsForNewUser(reclaimed);
            userEvent.fire(new UserEvent.Registered(UserJson.valueOf(reclaimed), asActingUser(reclaimed)));
            return reclaimed;
        }

        logger.infov("Creating a new user (provider={0}, subject={1}, email={2})", provider, subject, normalizedEmail);
        final UserEntity entity = new UserEntity();
        entity.generateId();
        entity.setEmail(normalizedEmail);
        entity.setLocale(resolvedLocale);
        entity.setAuthenticatedAt(LocalDateTime.now());
        try {
            repository.persistAndFlush(entity);
            linkIdentity(entity, provider, subject, normalizedEmail);
            tenantUserLinker.linkTenantsForNewUser(entity);
            final UserJson snapshot = UserJson.valueOf(entity);
            userEvent.fire(new UserEvent.Created(snapshot, asActingUser(entity)));
            userEvent.fire(new UserEvent.Registered(snapshot, asActingUser(entity)));
            return entity;
        } catch (PersistenceException e) {
            throw new AlreadyExistsException("Unable to create user", e);
        }
    }

    /**
     * Links an external identity to the given user, which makes the user active.
     */
    @Transactional
    protected void linkIdentity(final UserEntity user, final IdentityProvider provider, final String subject,
        final String email) {
        logger.infov("Linking identity to user (id={0}, provider={1}, subject={2})", user.getId(), provider, subject);
        final UserIdentityEntity identity = new UserIdentityEntity();
        identity.generateId();
        identity.setUser(user);
        identity.setProvider(provider);
        identity.setSubject(subject);
        identity.setEmail(email);
        identity.setLastUsedAt(LocalDateTime.now());
        try {
            identityRepository.persistAndFlush(identity);
        } catch (PersistenceException e) {
            throw new AlreadyExistsException("Identity is already linked to a user", e);
        }
        user.markActive();
    }

    public UserEntity getUser(final UUID userId) {
        logger.infov("Retrieving a user (id = {0})", userId);
        return repository.findByIdOptional(userId).orElseThrow(() -> new NotFoundException("User does not exist"));
    }

    @Transactional(TxType.MANDATORY)
    public UserEntity findOrCreateUser(final UserModel user, final UserModel actingUser) {
        if (user.getId() != null) {
            return repository.findByIdOptional(user.getId())
                .orElseThrow(() -> new NotFoundException("User does not exist"));
        } else if (user.getEmail() != null) {
            Optional<UserEntity> userByEmail = repository.findByEmail(user.getEmail());
            if (userByEmail.isPresent()) {
                return userByEmail.get();
            }

            UserEntity userEntity = new UserEntity();
            userEntity.generateId();
            userEntity.setEmail(user.getEmail());
            repository.persist(userEntity);
            userEvent.fire(new UserEvent.Created(UserJson.valueOf(userEntity), asActingUser(actingUser)));
            return userEntity;
        } else {
            throw new BadRequestException("Project member's email is missing");
        }
    }

    /**
     * Updates the account of the given user, who is also the acting user of the change.
     */
    @Transactional
    public CustomerModel updateUser(final UserModel user, final CustomerModel update) {
        logger.infov("Updating a user ({0})", update);
        final UserEntity entity = repository.findByIdWithAdditionalEmails(user.getId())
            .orElseThrow(() -> new NotFoundException("User not exist"));

        final boolean tenantRelevantChange = update.getFirstName() != null || update.getLastName() != null
            || update.getAddress() != null || update.getMobilePhoneNumber() != null
            || update.getBusinessPhoneNumber() != null || update.getPrivatePhoneNumber() != null;

        mergeUserFields(update, entity);

        final List<AdditionalEmailEntity> createdEmails = update.getAdditionalEmails() != null
            ? syncAdditionalEmails(entity, update.getAdditionalEmails())
            : List.of();
        final UserEntity mergedEntity = repository.mergeAndFlush(entity);

        final UserJson actingUser = asActingUser(user);
        final UserJson snapshot = UserJson.valueOf(mergedEntity);
        userEvent.fire(new UserEvent.Updated(snapshot, actingUser));
        if (tenantRelevantChange) {
            userEvent.fire(new UserEvent.ContactDataChanged(snapshot, actingUser));
        }
        createdEmails.forEach(additionalEmail -> userEvent.fire(new UserEvent.AdditionalEmailAdded(snapshot,
            additionalEmail.getEmail(), additionalEmail.getVerificationToken(), actingUser)));
        return mergedEntity;
    }

    private UserEntity mergeUserFields(final CustomerModel model, final UserEntity entity) {
        if (model.getFirstName() != null) {
            entity.setFirstName(model.getFirstName());
        }
        if (model.getLastName() != null) {
            entity.setLastName(model.getLastName());
        }
        if (model.getAddress() != null) {
            entity.setAddress(addressController.updateAddress(model.getAddress(), entity.getAddress()));
        }
        // an empty phone number removes it
        if (model.getMobilePhoneNumber() != null) {
            entity.setMobilePhoneNumber(model.getMobilePhoneNumber().isEmpty() ? null : model.getMobilePhoneNumber());
        }
        if (model.getBusinessPhoneNumber() != null) {
            entity.setBusinessPhoneNumber(
                model.getBusinessPhoneNumber().isEmpty() ? null : model.getBusinessPhoneNumber());
        }
        if (model.getPrivatePhoneNumber() != null) {
            entity.setPrivatePhoneNumber(
                model.getPrivatePhoneNumber().isEmpty() ? null : model.getPrivatePhoneNumber());
        }
        if (model.getLocale() != null) {
            entity.setLocale(model.getLocale());
        }
        if (model.getPlaceOfBirth() != null) {
            entity.setPlaceOfBirth(model.getPlaceOfBirth());
        }
        if (model.getDateOfBirth() != null) {
            entity.setDateOfBirth(model.getDateOfBirth());
        }
        return entity;
    }

    
    /**
     * Deletes a user. The user must not be the last active proprietor of a project, neither directly nor as the
     * last active OWNER or MANAGER of a proprietor organization: these projects have to be deleted or transferred
     * first. Organizations in which the user is the last active OWNER or MANAGER are deleted together with the
     * user, unless such an organization is the managing organization of a project.
     * The authorizations of the user's Apple identities are revoked after the commit (App Review
     * Guideline 5.1.1(v)); a failed revocation is logged and does not prevent the deletion.
     *
     * @throws ProprietorRequiredException if the user or one of its organizations is still required by a project
     */
    @Transactional
    public boolean deleteUser(final UserModel user) {
        final UUID userId = user.getId();
        logger.infov("Deleting a user (id = {0})", userId);
        final UserEntity entity = repository.findById(userId, LockModeType.PESSIMISTIC_WRITE);
        if (entity == null) {
            return false;
        }
        final List<OrganizationEntity> adminOrganizations = organizationRepository
            .findOrganizationEmployeesByUserId(userId).stream()
            .filter(employee -> employee.getRole() == EmployeeRole.OWNER
                || employee.getRole() == EmployeeRole.MANAGER)
            .map(OrganizationEmployeeEntity::getOrganization)
            .toList();
        final Map<UUID, ProjectEntity> proprietorProjects = new LinkedHashMap<>();
        projectRepository.findProjectsByUserIdAndRole(userId, MemberRole.PROPRIETOR)
            .forEach(project -> proprietorProjects.put(project.getId(), project));
        adminOrganizations.forEach(organization -> projectRepository
            .findProjectsByOrganizationIdAndRole(organization.getId(), MemberRole.PROPRIETOR)
            .forEach(project -> proprietorProjects.put(project.getId(), project)));
        final boolean soleProprietor = proprietorProjects.values().stream()
            .anyMatch(project -> project.countProprietors(userId, null) == 0);
        if (soleProprietor) {
            throw new ProprietorRequiredException("The user is the only active proprietor of at least one project, "
                + "directly or via an organization. "
                + "Transfer the ownership or delete these projects before deleting the account.");
        }
        final List<UUID> orphanedOrganizationIds = adminOrganizations.stream()
            .filter(organization -> !organization.hasActiveAdmin(userId))
            .map(OrganizationEntity::getId)
            .toList();
        if (orphanedOrganizationIds.stream().anyMatch(projectRepository::existsByManagingOrganizationId)) {
            throw new ProprietorRequiredException("The user is the last active owner or manager of an organization "
                + "that manages at least one project. Change the managing organization or delete these projects "
                + "before deleting the account.");
        }
        orphanedOrganizationIds.forEach(id -> organizationController.deleteOrganization(user, id));
        // Flush the organization deletions before the bulk delete of the user, which removes the employments
        // of the organizations via ON DELETE CASCADE and would otherwise let the flush find no rows to delete
        organizationRepository.flush();
        final Optional<UserJson> snapshot = repository.findByIdWithAdditionalEmails(userId).map(UserJson::valueOf);
        final List<UserIdentityEntity> appleIdentities = identityRepository
            .findByUserIdAndProvider(userId, IdentityProvider.APPLE).stream()
            .filter(identity -> identity.getRefreshToken() != null)
            .toList();
        final String avatarPrefix = entity.getAvatarKey();
        final boolean deleted = repository.remove(userId);
        if (deleted) {
            avatarController.deleteAvatarAfterCommit(avatarPrefix);
            snapshot.ifPresent(deletedUser -> userEvent.fire(new UserEvent.Deleted(deletedUser, asActingUser(user))));
            appleIdentities.forEach(identity -> identityRevocation.fire(new IdentityRevocationEvent(
                identity.getProvider(), identity.getSubject(), identity.getRefreshToken(),
                identity.getTokenClientId())));
        }
        return deleted;
    }

    /**
     * Stores the name an identity provider reported on the user, unless the user already has a name. Apple
     * provides the name only on the first authorization.
     */
    @Transactional
    public void applyProviderProfile(final UUID userId, final String firstName, final String lastName) {
        final UserEntity entity = repository.findByIdOptional(userId)
            .orElseThrow(() -> new NotFoundException("User not found"));
        if (isBlank(entity.getFirstName()) && isBlank(entity.getLastName())
            && (!isBlank(firstName) || !isBlank(lastName))) {
            logger.infov("Applying name reported by identity provider (id={0})", userId);
            entity.setFirstName(isBlank(firstName) ? null : firstName.trim());
            entity.setLastName(isBlank(lastName) ? null : lastName.trim());
            final UserEntity merged = repository.mergeAndFlush(entity);
            userEvent.fire(new UserEvent.Updated(UserJson.valueOf(merged), asActingUser(merged)));
        }
    }

    private static boolean isBlank(final String value) {
        return value == null || value.isBlank();
    }

    /**
     * Stores the refresh token of an identity, which is required to revoke the authorization later.
     */
    public void updateIdentityToken(final IdentityProvider provider, final String subject,
        final String refreshToken, final String clientId) {
        identityRepository.updateRefreshToken(provider, subject, refreshToken, clientId);
    }

    /**
     * Handles a server-to-server notification of Sign in with Apple. If the user stopped using the Apple ID with
     * REMSFAL or deleted it, the identity is removed; a user without any identity left becomes inactive.
     */
    @Transactional
    public void handleAppleNotification(final String type, final String subject) {
        logger.infov("Handling Apple notification (type={0}, subject={1})", type, subject);
        switch (type) {
            case "consent-revoked", "account-delete" ->
                identityRepository.deleteByProviderAndSubject(IdentityProvider.APPLE, subject);
            case "email-disabled" -> identityRepository.updateEmailDisabled(IdentityProvider.APPLE, subject, true);
            case "email-enabled" -> identityRepository.updateEmailDisabled(IdentityProvider.APPLE, subject, false);
            default -> logger.warnv("Ignoring unknown Apple notification type {0}", type);
        }
    }

    public boolean isVerifiedEmailForUser(final UUID userId, final String email) {
        final String normalized = email.trim().toLowerCase();
        final UserEntity entity = repository.findByIdWithAdditionalEmails(userId)
            .orElseThrow(() -> new NotFoundException("User not found"));
        if (normalized.equalsIgnoreCase(entity.getEmail())) {
            return true;
        }
        return entity.getAdditionalEmailEntities().stream()
            .anyMatch(ae -> ae.getEmail().equalsIgnoreCase(normalized) && ae.isVerified());
    }

    @Transactional
    public void verifyAdditionalEmail(final String verificationToken) {
        if (verificationToken == null || verificationToken.isBlank()) {
            throw new BadRequestException("Verification token is missing.");
        }
        final AdditionalEmailEntity additionalEmail = additionalEmailRepository
            .findByVerificationToken(verificationToken)
            .orElseThrow(() -> new NotFoundException("Verification token is invalid."));
        final LocalDateTime expiresAt = additionalEmail.getVerificationTokenExpiresAt();
        if (expiresAt == null || expiresAt.isBefore(LocalDateTime.now())) {
            throw new BadRequestException("Verification token has expired.");
        }
        additionalEmail.setVerified(true);
        additionalEmail.setVerificationToken(null);
        additionalEmail.setVerificationTokenExpiresAt(null);
        additionalEmailRepository.flush();
        userEvent.fire(new UserEvent.Updated(UserJson.valueOf(additionalEmail.getUser()),
            asActingUser(additionalEmail.getUser())));
    }

    private List<AdditionalEmailEntity> syncAdditionalEmails(UserEntity user, List<String> newEmailsRaw) {
        List<String> newEmails = newEmailsRaw.stream()
            .filter(Objects::nonNull)
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .map(String::toLowerCase)
            .distinct()
            .toList();

        if (newEmails.stream().anyMatch(email -> repository.findByEmail(email).isPresent())) {
            throw new AlreadyExistsException(
                "Alternative email must not be equal to an existing login email."
            );
        }

        Set<AdditionalEmailEntity> currentEmails = user.getAdditionalEmailEntities();
        currentEmails.removeIf(ae -> !newEmails.contains(ae.getEmail()));
        List<AdditionalEmailEntity> createdEmails = new ArrayList<>();

        Set<String> existingEmails = currentEmails.stream()
            .map(AdditionalEmailEntity::getEmail)
            .collect(Collectors.toSet());

        for (String email : newEmails) {

            if (existingEmails.contains(email)) {
                continue;
            }

            if (additionalEmailRepository.existsByEmail(email)) {
                throw new AlreadyExistsException(
                    "Alternative email already exists."
                );
            }

            AdditionalEmailEntity ae = new AdditionalEmailEntity();
            ae.generateId();
            ae.setUser(user);
            ae.setEmail(email);
            ae.setVerified(false);
            ae.setVerificationToken(UUID.randomUUID().toString());
            ae.setVerificationTokenExpiresAt(LocalDateTime.now()
                .plusHours(ADDITIONAL_EMAIL_VERIFICATION_TOKEN_VALID_HOURS));

            currentEmails.add(ae);
            createdEmails.add(ae);
        }
        return createdEmails;
    }

    /**
     * The acting user of an event only carries id, email and name, also if the user is an entity.
     */
    private static UserJson asActingUser(final UserModel user) {
        return UserJson.valueOf(user);
    }

}
