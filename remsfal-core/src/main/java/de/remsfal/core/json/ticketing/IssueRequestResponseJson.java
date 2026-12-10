package de.remsfal.core.json.ticketing;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.validation.NullOrNotBlank;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import jakarta.annotation.Nullable;

import java.util.UUID;

@Immutable
@ImmutableStyle
@Schema(description = "A tenant's answer to a request from a contractor. For an appointment request the tenant"
    + " either selects one of the proposed time slots or rejects the proposal with a reason in the message.")
@JsonDeserialize(as = ImmutableIssueRequestResponseJson.class)
@JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
public abstract class IssueRequestResponseJson {

    @NullOrNotBlank
    @Nullable
    @Schema(description = "Answer text; required for message requests and for rejecting an appointment proposal")
    public abstract String getMessage();

    @Nullable
    @Schema(description = "ID of the accepted time slot of an appointment request")
    public abstract UUID getSelectedSlotId();

}
