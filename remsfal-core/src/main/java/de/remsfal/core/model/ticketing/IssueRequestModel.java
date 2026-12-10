package de.remsfal.core.model.ticketing;

import java.time.Instant;
import java.util.UUID;

public interface IssueRequestModel {

    enum IssueRequestType {
        MESSAGE,
        APPOINTMENT
    }

    UUID getIssueRequestId();

    UUID getIssueId();

    UUID getOrganizationId();

    UUID getAgreementId();

    IssueRequestType getType();

    String getMessage();

    AppointmentModel getAppointment();

    Instant getCreatedAt();

    Instant getModifiedAt();

}
