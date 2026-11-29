package de.remsfal.ticketing.entity.dto;

import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.model.UserContext;
import de.remsfal.core.model.ticketing.AppointmentModel;
import de.remsfal.core.model.ticketing.MessagePurpose;

import jakarta.nosql.Column;

import java.util.List;
import java.util.UUID;

public abstract class AbstractTimelineEntity extends AbstractEntity {

    @Column("attachment_ids")
    protected List<UUID> attachmentIds;

    @Column("sender_id")
    protected UUID senderId;

    @Column("sender_name")
    protected String senderName;

    @Column("sender_role")
    protected String senderRole;

    @Column("purpose")
    protected String purpose;

    @Column("message")
    protected String message;

    // Named differently from the getAppointment()/setAppointment(AppointmentModel) domain accessors below:
    // JNoSQL Lite picks a field's reader by name match alone ("get" + field name), see IssueEntity.
    @Column("payload")
    protected String payloadJson;

    public List<UUID> getAttachmentIds() {
        return attachmentIds;
    }

    public void setAttachmentIds(final List<UUID> attachmentIds) {
        this.attachmentIds = attachmentIds;
    }

    public UUID getSenderId() {
        return senderId;
    }

    public void setSenderId(final UUID senderId) {
        this.senderId = senderId;
    }

    public String getSenderName() {
        return senderName;
    }

    public void setSenderName(final String senderName) {
        this.senderName = senderName;
    }

    public UserContext getSenderRole() {
        return senderRole != null ? UserContext.valueOf(senderRole) : null;
    }

    public void setSenderRole(final UserContext senderRole) {
        this.senderRole = senderRole != null ? senderRole.name() : null;
    }

    public void setSenderRole(final String senderRole) {
        this.senderRole = senderRole;
    }

    public MessagePurpose getPurpose() {
        return purpose != null ? MessagePurpose.valueOf(purpose) : null;
    }

    public void setPurpose(final MessagePurpose purpose) {
        this.purpose = purpose != null ? purpose.name() : null;
    }

    public void setPurpose(final String purpose) {
        this.purpose = purpose;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(final String message) {
        this.message = message;
    }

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

}
