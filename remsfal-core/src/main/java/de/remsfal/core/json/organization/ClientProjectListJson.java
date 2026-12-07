package de.remsfal.core.json.organization;

import tools.jackson.databind.annotation.JsonDeserialize;
import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.model.project.ProjectModel;
import jakarta.validation.constraints.NotNull;
import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import java.util.List;

@Immutable
@ImmutableStyle
@Schema(description = "A list of clients (projects with billing data) of a contractor organization")
@JsonDeserialize(as = ImmutableClientProjectListJson.class)
public abstract class ClientProjectListJson {

    @NotNull
    public abstract List<ClientProjectJson> getProjects();

    public static ClientProjectListJson valueOf(final List<? extends ProjectModel> projects) {
        final ImmutableClientProjectListJson.Builder builder = ImmutableClientProjectListJson.builder();
        for (ProjectModel project : projects) {
            builder.addProjects(ClientProjectJson.valueOf(project));
        }
        return builder.build();
    }
}
