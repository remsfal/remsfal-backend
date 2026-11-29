package de.remsfal.core.json.ticketing;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.model.ticketing.IssueRequestModel;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import jakarta.annotation.Nullable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Immutable
@ImmutableStyle
@Schema(description = "A request from a contractor to a tenant about an issue")
@JsonDeserialize(as = ImmutableIssueRequestJson.class)
@JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
public abstract class IssueRequestJson implements IssueRequestModel {

    @Null
    @Nullable
    @Schema(readOnly = true)
    @Override
    public abstract UUID getIssueRequestId();

    @Null
    @Nullable
    @JsonIgnore
    @Schema(readOnly = true, hidden = true)
    @Override
    public abstract UUID getIssueId();

    @Null
    @Nullable
    @Schema(readOnly = true)
    @Override
    public abstract UUID getOrganizationId();

    @Null
    @Nullable
    @Schema(readOnly = true)
    @Override
    public abstract UUID getAgreementId();

    @Nullable
    @Schema(description = "Type of the request, defaults to MESSAGE")
    @Override
    public abstract IssueRequestType getType();

    @NotNull
    @NotBlank
    @Nullable
    @Override
    public abstract String getMessage();

    @Valid
    @Nullable
    @Schema(description = "Proposed appointment, required if the type is APPOINTMENT")
    @Override
    public abstract AppointmentJson getAppointment();

    @Null
    @Nullable
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    @Schema(readOnly = true,
        description = "Attachments the contractor has sent with this request, including download URLs")
    public abstract List<IssueAttachmentJson> getAttachments();

    @Null
    @Nullable
    @Schema(readOnly = true)
    @Override
    public abstract Instant getCreatedAt();

    @Null
    @Nullable
    @Schema(readOnly = true)
    @Override
    public abstract Instant getModifiedAt();

    public static IssueRequestJson valueOf(final IssueRequestModel model) {
        return ImmutableIssueRequestJson.builder()
            .issueRequestId(model.getIssueRequestId())
            .issueId(model.getIssueId())
            .organizationId(model.getOrganizationId())
            .agreementId(model.getAgreementId())
            .type(model.getType())
            .message(model.getMessage())
            .appointment(AppointmentJson.valueOf(model.getAppointment()))
            .createdAt(model.getCreatedAt())
            .modifiedAt(model.getModifiedAt())
            .build();
    }

    public abstract IssueRequestJson withAttachments(final Iterable<? extends IssueAttachmentJson> attachments);

}
