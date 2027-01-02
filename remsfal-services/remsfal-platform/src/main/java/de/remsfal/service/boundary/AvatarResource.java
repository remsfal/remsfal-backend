package de.remsfal.service.boundary;

import java.io.InputStream;
import java.util.UUID;

import jakarta.inject.Inject;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.StreamingOutput;

import de.remsfal.common.authentication.RemsfalPrincipal;
import de.remsfal.core.api.AvatarEndpoint;
import de.remsfal.service.control.UserAvatarController;
import io.quarkus.security.Authenticated;

@Authenticated
public class AvatarResource implements AvatarEndpoint {

    @Inject
    RemsfalPrincipal principal;

    @Inject
    UserAvatarController avatarController;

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
