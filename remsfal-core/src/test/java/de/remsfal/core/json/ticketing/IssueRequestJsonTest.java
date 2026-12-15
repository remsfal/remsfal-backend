package de.remsfal.core.json.ticketing;

import de.remsfal.core.model.ticketing.IssueRequestModel;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class IssueRequestJsonTest {

    private static IssueRequestModel model(final UUID issueRequestId, final UUID issueId, final UUID organizationId,
        final UUID agreementId, final String message, final Instant createdAt, final Instant modifiedAt) {
        return new IssueRequestModel() {
            @Override public UUID getIssueRequestId() { return issueRequestId; }
            @Override public UUID getIssueId() { return issueId; }
            @Override public UUID getOrganizationId() { return organizationId; }
            @Override public UUID getAgreementId() { return agreementId; }
                        @Override public IssueRequestType getType() { return null; }
@Override public String getMessage() { return message; }
            @Override public de.remsfal.core.model.ticketing.AppointmentModel getAppointment() { return null; }
            @Override public Instant getCreatedAt() { return createdAt; }
            @Override public Instant getModifiedAt() { return modifiedAt; }
        };
    }

    @Test
    void valueOf_copiesAllFieldsFromModel() {
        final UUID issueRequestId = UUID.randomUUID();
        final UUID issueId = UUID.randomUUID();
        final UUID organizationId = UUID.randomUUID();
        final UUID agreementId = UUID.randomUUID();
        final Instant createdAt = Instant.now();
        final Instant modifiedAt = Instant.now();

        final IssueRequestModel m = model(issueRequestId, issueId, organizationId, agreementId,
            "Bitte um Rueckmeldung", createdAt, modifiedAt);

        final IssueRequestJson json = IssueRequestJson.valueOf(m);

        assertEquals(issueRequestId, json.getIssueRequestId());
        assertEquals(issueId, json.getIssueId());
        assertEquals(organizationId, json.getOrganizationId());
        assertEquals(agreementId, json.getAgreementId());
        assertEquals("Bitte um Rueckmeldung", json.getMessage());
        assertEquals(createdAt, json.getCreatedAt());
        assertEquals(modifiedAt, json.getModifiedAt());
        assertNull(json.getAttachments());
    }

    @Test
    void withAttachments_setsResolvedAttachments() {
        final UUID attachmentId = UUID.randomUUID();
        final IssueAttachmentJson attachment = ImmutableIssueAttachmentJson.builder()
            .attachmentId(attachmentId)
            .fileName("plan.pdf")
            .build();

        final IssueRequestJson json = IssueRequestJson.valueOf(model(UUID.randomUUID(), UUID.randomUUID(),
            UUID.randomUUID(), UUID.randomUUID(), "Plan anbei", Instant.now(), Instant.now()))
            .withAttachments(List.of(attachment));

        assertEquals(List.of(attachment), json.getAttachments());
    }
}
