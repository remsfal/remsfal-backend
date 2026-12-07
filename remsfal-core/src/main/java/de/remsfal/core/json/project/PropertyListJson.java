package de.remsfal.core.json.project;

import tools.jackson.databind.annotation.JsonDeserialize;

import de.remsfal.core.ImmutableStyle;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import java.util.List;

/**
 * Author: Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Immutable
@ImmutableStyle
@Schema(description = "A list of properties")
@JsonDeserialize(as = ImmutablePropertyJson.class)
public abstract class PropertyListJson {
    // Validation is not required, because it is read-only.

    @Schema(readOnly = true)
    public abstract List<RentalUnitTreeNodeJson> getProperties();

}
