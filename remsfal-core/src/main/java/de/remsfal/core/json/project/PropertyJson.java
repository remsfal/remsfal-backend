package de.remsfal.core.json.project;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Derived;
import org.immutables.value.Value.Immutable;

import tools.jackson.databind.annotation.JsonDeserialize;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.json.RentalUnitJson;
import de.remsfal.core.model.project.PropertyModel;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Immutable
@ImmutableStyle
@Schema(description = "A property")
@JsonDeserialize(as = ImmutablePropertyJson.class)
public abstract class PropertyJson extends RentalUnitJson implements PropertyModel {

    @Derived
    @Override
    public Float getSpace() {
        return PropertyModel.super.getSpace();
    }

    public static PropertyJson valueOf(final PropertyModel model) {
        return model == null ? null : ImmutablePropertyJson.builder()
            .id(model.getId())
            .title(model.getTitle())
            .location(model.getLocation())
            .description(model.getDescription())
            .landRegistry(model.getLandRegistry())
            .cadastralDistrict(model.getCadastralDistrict())
            .sheetNumber(model.getSheetNumber())
            .plotNumber(model.getPlotNumber())
            .cadastralSection(model.getCadastralSection())
            .plot(model.getPlot())
            .economyType(model.getEconomyType())
            .plotArea(model.getPlotArea())
            .build();
    }

}
