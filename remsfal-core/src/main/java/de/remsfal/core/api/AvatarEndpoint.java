package de.remsfal.core.api;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;

@Path("api/v1/users/{userId}/avatar")
public interface AvatarEndpoint {

    String MEDIA_TYPE = "image/webp";

    @GET
    @Produces(MEDIA_TYPE)
    @Operation(summary = "Retrieve the avatar for a user ID",
        description = "Available to the owner and users sharing a project as members or tenants.")
    @APIResponse(responseCode = "200", description = "Avatar image",
        content = @Content(mediaType = MEDIA_TYPE, schema = @Schema(type = SchemaType.STRING, format = "binary")))
    @APIResponse(responseCode = "400", description = "Invalid avatar size")
    @APIResponse(responseCode = "401", description = "No user authentication provided via session cookie")
    @APIResponse(responseCode = "404", description = "Avatar not found or inaccessible")
    Response getAvatar(
        @PathParam("userId") UUID userId,
        @Parameter(required = true, schema = @Schema(type = SchemaType.INTEGER, enumeration = {"64", "128", "512"}))
        @QueryParam("size") @NotNull String size);

}
