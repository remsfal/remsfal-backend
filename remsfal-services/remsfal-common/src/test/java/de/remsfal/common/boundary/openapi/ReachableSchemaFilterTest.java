package de.remsfal.common.boundary.openapi;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.models.OpenAPI;
import org.eclipse.microprofile.openapi.models.media.Schema;
import org.junit.jupiter.api.Test;

class ReachableSchemaFilterTest {

    private static Schema ref(final String name) {
        return OASFactory.createSchema().ref("#/components/schemas/" + name);
    }

    private static OpenAPI document() {
        return OASFactory.createOpenAPI()
            .paths(OASFactory.createPaths()
                .addPathItem("/api/v1/projects/{projectId}", OASFactory.createPathItem()
                    .addParameter(OASFactory.createParameter().name("projectId").schema(ref("UUID")))
                    .GET(OASFactory.createOperation()
                        .responses(OASFactory.createAPIResponses()
                            .addAPIResponse("200", OASFactory.createAPIResponse()
                                .content(OASFactory.createContent()
                                    .addMediaType("application/json", OASFactory.createMediaType()
                                        .schema(ref("ProjectJson")))))))
                    .PATCH(OASFactory.createOperation()
                        .requestBody(OASFactory.createRequestBody()
                            .content(OASFactory.createContent()
                                .addMediaType("application/json", OASFactory.createMediaType()
                                    .schema(OASFactory.createSchema()
                                        .addAllOf(ref("ProjectPatchJson")))))))))
            .components(OASFactory.createComponents()
                .addSchema("UUID", OASFactory.createSchema())
                .addSchema("ProjectJson", OASFactory.createSchema()
                    .addProperty("members", OASFactory.createSchema().items(ref("MemberJson"))))
                .addSchema("MemberJson", OASFactory.createSchema()
                    .addProperty("role", ref("MemberRole")))
                .addSchema("MemberRole", OASFactory.createSchema())
                .addSchema("ProjectPatchJson", OASFactory.createSchema())
                // referenced by nothing
                .addSchema("IssueJson", OASFactory.createSchema()
                    .addProperty("status", ref("IssueStatus")))
                .addSchema("IssueStatus", OASFactory.createSchema())
                // only referenced by itself
                .addSchema("TreeNodeJson", OASFactory.createSchema()
                    .addProperty("children", OASFactory.createSchema().items(ref("TreeNodeJson")))));
    }

    @Test
    void filterOpenAPI_SUCCESS_keepsOnlyReachableSchemas() {
        final OpenAPI openAPI = document();

        new ReachableSchemaFilter().filterOpenAPI(openAPI);

        assertEquals(Set.of("UUID", "ProjectJson", "MemberJson", "MemberRole", "ProjectPatchJson"),
            openAPI.getComponents().getSchemas().keySet());
    }

    @Test
    void filterOpenAPI_SUCCESS_removesAllSchemasWithoutPaths() {
        final OpenAPI openAPI = document().paths(null);

        new ReachableSchemaFilter().filterOpenAPI(openAPI);

        assertEquals(Set.of(), openAPI.getComponents().getSchemas().keySet());
    }

}
