package de.remsfal.core.json.project;

import tools.jackson.databind.annotation.JsonDeserialize;
import de.remsfal.core.ImmutableStyle;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value;

import java.util.List;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Value.Immutable
@ImmutableStyle
@Schema(description = "List of organizations assigned to a project")
@JsonDeserialize(as = ImmutableOrganizationMemberListJson.class)
public abstract class OrganizationMemberListJson {

    public abstract List<OrganizationMemberJson> getOrganizations();

    public static OrganizationMemberListJson valueOf(final List<OrganizationMemberJson> organizations) {
        return ImmutableOrganizationMemberListJson.builder()
            .organizations(organizations)
            .build();
    }
}
