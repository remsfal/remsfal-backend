package de.remsfal.core.api;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.groups.ConvertGroup;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PATCH;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType;
import org.eclipse.microprofile.openapi.annotations.media.Content;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.eclipse.microprofile.openapi.annotations.media.SchemaProperty;
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter;
import org.eclipse.microprofile.openapi.annotations.parameters.RequestBody;
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse;
import org.jboss.resteasy.plugins.providers.multipart.MultipartFormDataInput;

import de.remsfal.core.json.UserJson;
import de.remsfal.core.validation.PatchValidation;

/**
 * @author: Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Path(UserEndpoint.CONTEXT + "/" + UserEndpoint.VERSION)
public interface UserEndpoint {

    String CONTEXT = "api";
    String VERSION = "v1";
    String SERVICE = "user";
    String OWN_AVATAR_PATH = SERVICE + "/avatar";
    String FILE_PART = "file";
    String MEDIA_TYPE = "image/webp";

    @GET
    @Path(SERVICE)
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Retrieve information of this user identified by the cookie.")
    @APIResponse(responseCode = "200", description = "Information about the logged in user was successfully returned")
    @APIResponse(responseCode = "401", description = "No user authentication provided via session cookie")
    UserJson getUser();

    @PATCH
    @Path(SERVICE)
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Update information of this user identified by the cookie.")
    @APIResponse(responseCode = "200", description = "Information about the logged in user was successfully updated")
    @APIResponse(responseCode = "401", description = "No user authentication provided via session cookie")
    UserJson updateUser(
        @Parameter(description = "User information", required = true)
        @Valid @ConvertGroup(to = PatchValidation.class) UserJson user
    );

    @DELETE
    @Path(SERVICE)
    @Operation(summary = "Delete this user identified by the cookie.",
        description = "Organizations in which the user is the last active employee with role OWNER or MANAGER "
            + "are deleted together with the user. Projects in which the user is the only active proprietor, "
            + "directly or via such an organization, have to be deleted or transferred first. The same applies "
            + "to projects managed by such an organization.")
    @APIResponse(responseCode = "204", description = "The former logged in user was deleted successfully")
    @APIResponse(responseCode = "401", description = "No user authentication provided via session cookie")
    @APIResponse(responseCode = "409", description = "The user is the only active proprietor of a project or the "
        + "last active owner or manager of an organization that is required by a project")
    void deleteUser();

    @PUT
    @Path(OWN_AVATAR_PATH)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_JSON)
    @Operation(summary = "Upload or replace the avatar of the signed-in user")
    @RequestBody(content = @Content(mediaType = MediaType.MULTIPART_FORM_DATA,
        schema = @Schema(type = SchemaType.OBJECT, requiredProperties = {FILE_PART},
            properties = @SchemaProperty(name = FILE_PART, type = SchemaType.STRING, format = "binary"))))
    @APIResponse(responseCode = "200", description = "Avatar saved and updated user returned")
    @APIResponse(responseCode = "400", description = "Expected exactly one decodable image in the file part")
    @APIResponse(responseCode = "401", description = "No user authentication provided via session cookie")
    @APIResponse(responseCode = "413", description = "Image exceeds the file size or pixel limit")
    @APIResponse(responseCode = "415", description = "Unsupported image type")
    UserJson putAvatar(@Parameter(hidden = true) MultipartFormDataInput input);

    @DELETE
    @Path(OWN_AVATAR_PATH)
    @Operation(summary = "Remove the avatar of the signed-in user")
    @APIResponse(responseCode = "204", description = "The user has no avatar")
    @APIResponse(responseCode = "401", description = "No user authentication provided via session cookie")
    void deleteAvatar();

    @GET
    @Path("users/{userId}/avatar")
    @Produces(MEDIA_TYPE)
    @Operation(summary = "Retrieve the signed-in user's avatar")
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
