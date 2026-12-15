package de.remsfal.ticketing.entity.dto;

import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.model.ticketing.AppointmentModel;
import de.remsfal.core.model.ticketing.IssueRequestModel;

import jakarta.nosql.Column;
import jakarta.nosql.Entity;
import jakarta.nosql.Id;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Entity("issue_requests")
public class IssueRequestEntity extends AbstractEntity implements IssueRequestModel {

    @Id
    private IssueRequestKey key;

    @Column("agreement_id")
    private UUID agreementId;

    // Named differently from the getType() domain accessor, see payloadJson below.
    @Column("type")
    private String requestType;

    @Column("message")
    private String message;

    // Named differently from the getAppointment()/setAppointment(AppointmentModel) domain accessors below:
    // JNoSQL Lite picks a field's reader by name match alone ("get" + field name), see IssueEntity.
    @Column("payload")
    private String payloadJson;

    @Column("attachment_ids")
    private List<UUID> attachmentIds;

    public IssueRequestKey getKey() {
        return key;
    }

    public void setKey(final IssueRequestKey key) {
        this.key = key;
    }

    @Override
    public UUID getIssueId() {
        return Optional.ofNullable(key)
            .map(IssueRequestKey::getIssueId)
            .orElse(null);
    }

    public void setIssueId(final UUID issueId) {
        if (this.key == null) {
            this.key = new IssueRequestKey();
        }
        this.key.setIssueId(issueId);
    }

    @Override
    public UUID getOrganizationId() {
        return Optional.ofNullable(key)
            .map(IssueRequestKey::getOrganizationId)
            .orElse(null);
    }

    public void setOrganizationId(final UUID organizationId) {
        if (this.key == null) {
            this.key = new IssueRequestKey();
        }
        this.key.setOrganizationId(organizationId);
    }

    @Override
    public UUID getIssueRequestId() {
        return Optional.ofNullable(key)
            .map(IssueRequestKey::getIssueRequestId)
            .orElse(null);
    }

    public void setIssueRequestId(final UUID issueRequestId) {
        if (this.key == null) {
            this.key = new IssueRequestKey();
        }
        this.key.setIssueRequestId(issueRequestId);
    }

    @Override
    public UUID getAgreementId() {
        return agreementId;
    }

    public void setAgreementId(final UUID agreementId) {
        this.agreementId = agreementId;
    }

    @Override
    public String getMessage() {
        return message;
    }

    public void setMessage(final String message) {
        this.message = message;
    }

    @Override
    public IssueRequestType getType() {
        return requestType != null ? IssueRequestType.valueOf(requestType) : IssueRequestType.MESSAGE;
    }

    public void setType(final IssueRequestType type) {
        this.requestType = type != null ? type.name() : null;
    }

    public String getRequestType() {
        return requestType;
    }

    public void setRequestType(final String requestType) {
        this.requestType = requestType;
    }

    @Override
    public AppointmentJson getAppointment() {
        return readAppointmentPayload(payloadJson);
    }

    public void setAppointment(final AppointmentModel appointment) {
        this.payloadJson = writeAppointmentPayload(appointment);
    }

    // Getter/setter for the raw JSON string, required by JNoSQL Lite for field read/write access
    public String getPayloadJson() {
        return payloadJson;
    }

    public void setPayloadJson(final String payloadJson) {
        this.payloadJson = payloadJson;
    }

    public List<UUID> getAttachmentIds() {
        return attachmentIds;
    }

    public void setAttachmentIds(final List<UUID> attachmentIds) {
        this.attachmentIds = attachmentIds;
    }

}
