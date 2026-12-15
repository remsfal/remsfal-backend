package de.remsfal.core.json.ticketing;

import de.remsfal.core.ImmutableStyle;
import de.remsfal.core.model.ticketing.AppointmentModel;
import de.remsfal.core.validation.ValidTimeSlots;

import org.eclipse.microprofile.openapi.annotations.media.Schema;
import org.immutables.value.Value.Immutable;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import jakarta.annotation.Nullable;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Null;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Immutable
@ImmutableStyle
@Schema(description = "Structured appointment coordination between a contractor and a tenant."
    + " Clients only provide the proposed time slots and, when rescheduling, the appointment to replace.")
@JsonDeserialize(as = ImmutableAppointmentJson.class)
@JsonNaming(PropertyNamingStrategies.LowerCamelCaseStrategy.class)
public abstract class AppointmentJson implements AppointmentModel {

    @Null
    @Nullable
    @Schema(readOnly = true, description = "ID of the proposal, equal to the ID of the appointment request")
    @Override
    public abstract UUID getProposalId();

    @Null
    @Nullable
    @Schema(readOnly = true, description = "Stable ID of the appointment, also used as calendar UID; assigned"
        + " once a time slot is accepted")
    @Override
    public abstract UUID getAppointmentId();

    @Null
    @Nullable
    @Schema(readOnly = true)
    @Override
    public abstract AppointmentStatus getStatus();

    @Valid
    @NotNull
    @ValidTimeSlots
    @Nullable
    @Schema(description = "Proposed time slots (2 to 5)")
    @Override
    public abstract List<TimeSlotJson> getTimeSlots();

    @Null
    @Nullable
    @Schema(readOnly = true, description = "ID of the time slot the tenant has chosen")
    @Override
    public abstract UUID getSelectedSlotId();

    @Null
    @Nullable
    @Schema(readOnly = true, description = "Reason given for a rejection or cancellation")
    @Override
    public abstract String getReason();

    @Nullable
    @Schema(description = "ID of an already scheduled appointment that this proposal reschedules")
    @Override
    public abstract UUID getReplacesAppointmentId();

    @Null
    @Nullable
    @Schema(readOnly = true, description = "Revision of the appointment, used as calendar SEQUENCE; assigned"
        + " once a time slot is accepted")
    @Override
    public abstract Integer getSequence();

    @JsonIgnore
    @Override
    public Optional<de.remsfal.core.model.ticketing.TimeSlotModel> getSelectedSlot() {
        return AppointmentModel.super.getSelectedSlot();
    }

    public static AppointmentJson valueOf(final AppointmentModel model) {
        if (model == null) {
            return null;
        }
        if (model instanceof AppointmentJson json) {
            return json;
        }
        return ImmutableAppointmentJson.builder()
            .proposalId(model.getProposalId())
            .appointmentId(model.getAppointmentId())
            .status(model.getStatus())
            .timeSlots(model.getTimeSlots() == null ? null
                : model.getTimeSlots().stream().map(TimeSlotJson::valueOf).toList())
            .selectedSlotId(model.getSelectedSlotId())
            .reason(model.getReason())
            .replacesAppointmentId(model.getReplacesAppointmentId())
            .sequence(model.getSequence())
            .build();
    }

}
