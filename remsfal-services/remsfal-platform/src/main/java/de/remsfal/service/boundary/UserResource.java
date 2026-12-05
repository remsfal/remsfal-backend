package de.remsfal.service.boundary;

import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

import org.jboss.resteasy.plugins.providers.multipart.MultipartFormDataInput;

import de.remsfal.core.api.UserEndpoint;
import de.remsfal.common.authentication.RemsfalPrincipal;
import de.remsfal.common.boundary.MultipartAttachmentProcessor;
import de.remsfal.core.json.UserJson;
import de.remsfal.core.model.CustomerModel;
import de.remsfal.core.model.UserContext;
import de.remsfal.core.model.UserModel;
import de.remsfal.service.control.ContractorController;
import de.remsfal.service.control.ProjectController;
import de.remsfal.service.control.RentalAgreementController;
import de.remsfal.service.control.UserAvatarController;
import de.remsfal.service.control.UserController;

import io.micrometer.core.annotation.Timed;

import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Authenticated
public class UserResource implements UserEndpoint {

    @Inject
    RemsfalPrincipal principal;

    @Inject
    UserController userController;

    @Inject
    UserAvatarController avatarController;

    @Inject
    ProjectController projectController;

    @Inject
    ContractorController contractorController;

    @Inject
    RentalAgreementController agreementController;

    @Override
    @Timed("get_user_timer")
    public UserJson getUser() {
        final CustomerModel user = userController.getUser(principal.getId());
        final Set<UserContext> userRoles = getUserContexts(user);
        return UserJson.valueOf(user, userRoles);
    }

    private Set<UserContext> getUserContexts(final UserModel user) {
        final Set<UserContext> userContexts = new HashSet<>();
        if (!projectController.getProjects(user, 0, 1).isEmpty()) {
            userContexts.add(UserContext.MANAGER);
        }
        if (contractorController.isContractorEmployee(user)) {
            userContexts.add(UserContext.CONTRACTOR);
        }
        if (!agreementController.getRentalAgreements(user).isEmpty()) {
            userContexts.add(UserContext.TENANT);
        }
        return userContexts;
    }

    @Override
    @Timed("update_user_timer")
    public UserJson updateUser(final UserJson user) {
        final CustomerModel updatedUser = userController.updateUser(principal, user);
        return UserJson.valueOf(updatedUser);
    }

    @Override
    @Timed("delete_user_timer")
    public void deleteUser() {
        if (!userController.deleteUser(principal)) {
            throw new NotFoundException();
        }
    }

    @Override
    public UserJson putAvatar(final MultipartFormDataInput input) {
        return avatarController.replaceAvatar(principal,
            MultipartAttachmentProcessor.extractFilePart(input, FILE_PART));
    }

    @Override
    public void deleteAvatar() {
        avatarController.deleteAvatar(principal);
    }

    @Override
    public Response getAvatar(final UUID userId, final String size) {
        if (!"64".equals(size) && !"128".equals(size) && !"512".equals(size)) {
            throw new BadRequestException("Invalid avatar size");
        }
        final InputStream image = avatarController.getAvatar(principal, userId, Integer.parseInt(size));
        final StreamingOutput body = output -> {
            try (image) {
                image.transferTo(output);
            }
        };
        return Response.ok(body, MEDIA_TYPE).build();
    }

}
