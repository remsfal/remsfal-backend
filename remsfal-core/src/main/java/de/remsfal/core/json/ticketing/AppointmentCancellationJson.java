package de.remsfal.core.json.ticketing;

import de.remsfal.core.ImmutableStyle;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Immutable
@ImmutableStyle
@Schema(description = "Cancellation of a scheduled appointment")
@JsonDeserialize(as = ImmutableAppointmentCancellationJson.class)
@JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
public abstract class AppointmentCancellationJson {

    @NotNull
    @NotBlank
    @Nullable
    @Schema(description = "Reason for the cancellation", required = true)
    public abstract String getReason();

}
