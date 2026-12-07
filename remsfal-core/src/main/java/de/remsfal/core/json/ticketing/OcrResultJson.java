package de.remsfal.core.json.ticketing;

import tools.jackson.databind.annotation.JsonDeserialize;

import de.remsfal.core.ImmutableStyle;

import java.util.UUID;

import org.immutables.value.Value.Immutable;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Immutable
@ImmutableStyle
@JsonDeserialize(as = ImmutableOcrResultJson.class)
public abstract class OcrResultJson {

    public abstract UUID getSessionId();

    public abstract UUID getMessageId();

    public abstract String getExtractedText();

}
