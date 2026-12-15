package de.remsfal.ticketing.entity.dto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import de.remsfal.core.json.ticketing.AppointmentJson;
import de.remsfal.core.model.ticketing.AppointmentModel;

import jakarta.nosql.Column;

import java.time.Instant;

public abstract class AbstractEntity {

    private static final ObjectMapper PAYLOAD_MAPPER = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    @Column("created_at")
    protected Instant createdAt;

    @Column("modified_at")
    protected Instant modifiedAt;

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getModifiedAt() {
        return modifiedAt;
    }

    public void setModifiedAt(Instant modifiedAt) {
        this.modifiedAt = modifiedAt;
    }

    public void touch() {
        this.modifiedAt = Instant.now();
    }

    /**
     * Reads the appointment payload stored as JSON in a {@code payload} TEXT column.
     */
    protected static AppointmentJson readAppointmentPayload(final String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return PAYLOAD_MAPPER.readValue(json, AppointmentJson.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid JSON stored in payload column", e);
        }
    }

    /**
     * Serializes an appointment payload to JSON for a {@code payload} TEXT column.
     */
    protected static String writeAppointmentPayload(final AppointmentModel appointment) {
        if (appointment == null) {
            return null;
        }
        try {
            return PAYLOAD_MAPPER.writeValueAsString(AppointmentJson.valueOf(appointment));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize appointment payload", e);
        }
    }

}
