package de.remsfal.core.json.ticketing;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.model.ticketing.TimeSlotModel;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import jakarta.annotation.Nullable;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;

import java.time.Instant;
import java.util.UUID;

@Immutable
@ImmutableStyle
@Schema(description = "A time window proposed for an appointment")
@JsonDeserialize(as = ImmutableTimeSlotJson.class)
@JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
public abstract class TimeSlotJson implements TimeSlotModel {

    @Null
    @Nullable
    @Schema(readOnly = true, description = "Server-assigned ID of the time slot")
    @Override
    public abstract UUID getSlotId();

    @NotNull
    @Nullable
    @Schema(description = "Start of the time slot (ISO-8601, UTC or with offset)",
        examples = {"2026-12-03T07:00:00Z"})
    @Override
    public abstract Instant getStart();

    @NotNull
    @Nullable
    @Schema(description = "End of the time slot (ISO-8601, UTC or with offset)",
        examples = {"2026-12-03T09:00:00Z"})
    @Override
    public abstract Instant getEnd();

    public static TimeSlotJson valueOf(final TimeSlotModel model) {
        if (model == null) {
            return null;
        }
        if (model instanceof TimeSlotJson json) {
            return json;
        }
        return ImmutableTimeSlotJson.builder()
            .slotId(model.getSlotId())
            .start(model.getStart())
            .end(model.getEnd())
            .build();
    }

}
