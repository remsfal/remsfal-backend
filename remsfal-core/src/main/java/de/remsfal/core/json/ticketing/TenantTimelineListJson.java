package de.remsfal.core.json.ticketing;

import java.util.List;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.model.ticketing.TimelineModel;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import tools.jackson.databind.annotation.JsonDeserialize;

@Immutable
@ImmutableStyle
@Schema(description = "A list of issue timelines")
@JsonDeserialize(as = ImmutableTenantTimelineListJson.class)
public abstract class TenantTimelineListJson {
    // Validation is not required, because it is read-only.

    @Schema(description = "Timeline entries", readOnly = true)
    public abstract List<TenantTimelineJson> getTimelines();

    public static TenantTimelineListJson valueOf(final List<? extends TimelineModel> timelines) {
        return ImmutableTenantTimelineListJson.builder()
            .timelines(timelines.stream()
                .map(TenantTimelineJson::valueOf)
                .toList())
            .build();
    }

}
