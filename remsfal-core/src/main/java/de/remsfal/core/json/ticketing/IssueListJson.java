package de.remsfal.core.json.ticketing;

import java.util.List;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.model.ticketing.IssueModel;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import tools.jackson.databind.annotation.JsonDeserialize;

import jakarta.annotation.Nullable;

/**
 * @author Alexander Stanik [alexander.stanik@htw-berlin.de]
 */
@Immutable
@ImmutableStyle
@Schema(description = "A cursor-paginated list of issues")
@JsonDeserialize(as = ImmutableIssueListJson.class)
public abstract class IssueListJson {
    // Validation is not required, because it is read-only.

    @Schema(description = "Opaque cursor to fetch the next page with; absent/null if there is no further page",
        readOnly = true)
    @Nullable
    public abstract String getNextCursor();

    @Schema(description = "Number of elements in this page", minimum = "0", maximum = "500",
        readOnly = true, required = true)
    public abstract Integer getSize();

    public abstract List<IssueItemJson> getIssues();

    public static IssueListJson valueOfProjectIssues(final List<? extends IssueModel> issues,
        final String nextCursor) {
        return ImmutableIssueListJson.builder()
            .size(issues.size())
            .nextCursor(nextCursor)
            .issues(issues.stream()
                .map(IssueItemJson::valueOfProjectIssue)
                .toList())
            .build();
    }

}
