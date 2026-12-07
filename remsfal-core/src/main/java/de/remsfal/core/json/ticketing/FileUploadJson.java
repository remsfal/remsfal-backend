package de.remsfal.core.json.ticketing;

import org.immutables.value.Value.Immutable;

import tools.jackson.databind.annotation.JsonDeserialize;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.model.ticketing.FileUploadModel;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Immutable
@ImmutableStyle
@JsonDeserialize(as = ImmutableFileUploadJson.class)
public abstract class FileUploadJson implements FileUploadModel {

}
