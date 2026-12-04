package de.remsfal.ticketing.boundary.contractor;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.datastax.oss.quarkus.test.CassandraTestResource;

import de.remsfal.ticketing.AbstractTicketingTest;
import de.remsfal.ticketing.TicketingTestData;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.http.Cookie;
import io.restassured.path.json.JsonPath;
import jakarta.ws.rs.core.MediaType;

/**
 * End-to-end appointment coordination over REST: the contractor proposes time slots, the tenant accepts one, both
 * download the generated calendar file, and the contractor cancels the appointment.
 */
@QuarkusTest
@QuarkusTestResource(CassandraTestResource.class)
class ContractorAppointmentResourceTest extends AbstractTicketingTest {

    static final String ISSUE_BASE_PATH = "/ticketing/v1/issues";
    static final String ORDER_MANAGEMENT_PATH = "/ticketing/v1/order-management";
    static final String TENANT_ISSUES_PATH = "/ticketing/v1/tenant-relations/issues";
    static final String JSON_PART = MediaType.APPLICATION_JSON_TYPE.withCharset("UTF-8").toString();

    final UUID organizationId = TicketingTestData.ORGANIZATION_ID;
    final UUID agreementId = UUID.randomUUID();

    String issueId;

    @BeforeEach
    void setUpIssueAndQuotationRequest() {
        final String issueJson = "{ \"projectId\":\"" + TicketingTestData.PROJECT_ID + "\","
            + "\"title\":\"Heizung defekt\",\"type\":\"TASK\","
            + "\"agreementId\":\"" + agreementId + "\",\"visibleToTenants\":true }";
        issueId = given()
            .cookie(buildManagerCookie(TicketingTestData.MANAGER_PROJECT_ROLES))
            .contentType(ContentType.JSON)
            .body(issueJson)
            .post(ISSUE_BASE_PATH)
            .then()
            .statusCode(201)
            .extract().path("id");

        final String requestJson = "{ \"contractors\":[{\"id\":\"" + UUID.randomUUID()
            + "\",\"name\":\"Bauservice GmbH\",\"organizationId\":\"" + organizationId + "\"}] }";
        given()
            .cookie(buildManagerCookie(TicketingTestData.MANAGER_PROJECT_ROLES))
            .contentType(ContentType.JSON)
            .body(requestJson)
            .post(ISSUE_BASE_PATH + "/" + issueId + "/quotation-request")
            .then()
            .statusCode(201);
    }

    private Cookie contractorCookie() {
        return buildCookie(UUID.randomUUID(), "contractor@test.com", "Contractor Manager",
            Map.of(), Map.of(organizationId.toString(), "MANAGER"), Map.of());
    }

    private Cookie tenantCookie() {
        return buildCookie(UUID.randomUUID(), "tenant@example.com", "Tenant", Map.of(), Map.of(),
            Map.of(agreementId.toString(), TicketingTestData.PROJECT_ID.toString()));
    }

    private static String slot(final Instant start, final int hours) {
        return "{\"start\":\"" + start + "\",\"end\":\"" + start.plus(hours, ChronoUnit.HOURS) + "\"}";
    }

    private static String appointmentRequest(final String slots, final String replaces) {
        return "{ \"type\":\"APPOINTMENT\",\"message\":\"Wann passt es Ihnen?\","
            + "\"appointment\":{\"timeSlots\":[" + slots + "]"
            + (replaces != null ? ",\"replacesAppointmentId\":\"" + replaces + "\"" : "") + "} }";
    }

    private static String twoSlots() {
        final Instant base = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        return slot(base, 2) + "," + slot(base.plus(1, ChronoUnit.DAYS), 2);
    }

    private JsonPath proposeAppointment() {
        return given()
            .cookie(contractorCookie())
            .multiPart("request", appointmentRequest(twoSlots(), null), JSON_PART)
            .post(ORDER_MANAGEMENT_PATH + "/" + issueId + "/requests")
            .then()
            .statusCode(200)
            .body("type", equalTo("APPOINTMENT"))
            .body("appointment.status", equalTo("PROPOSED"))
            .body("appointment.proposalId", notNullValue())
            .body("appointment.appointmentId", nullValue())
            .body("appointment.timeSlots", hasSize(2))
            .body("appointment.timeSlots[0].slotId", notNullValue())
            .extract().jsonPath();
    }

    @Test
    void createRequest_FAILED_singleTimeSlot_returns400() {
        final Instant start = Instant.now().plus(2, ChronoUnit.DAYS);
        given()
            .cookie(contractorCookie())
            .multiPart("request", appointmentRequest(slot(start, 2), null), JSON_PART)
            .post(ORDER_MANAGEMENT_PATH + "/" + issueId + "/requests")
            .then()
            .statusCode(400);
    }

    @Test
    void createRequest_FAILED_overlappingTimeSlots_returns400() {
        final Instant start = Instant.now().plus(2, ChronoUnit.DAYS);
        given()
            .cookie(contractorCookie())
            .multiPart("request", appointmentRequest(slot(start, 2) + "," + slot(start.plus(1, ChronoUnit.HOURS), 2),
                null), JSON_PART)
            .post(ORDER_MANAGEMENT_PATH + "/" + issueId + "/requests")
            .then()
            .statusCode(400);
    }

    @Test
    void createRequest_FAILED_timeSlotInPast_returns400() {
        final Instant start = Instant.now().minus(2, ChronoUnit.DAYS);
        given()
            .cookie(contractorCookie())
            .multiPart("request", appointmentRequest(slot(start, 2) + "," + slot(start.plus(1, ChronoUnit.DAYS), 2),
                null), JSON_PART)
            .post(ORDER_MANAGEMENT_PATH + "/" + issueId + "/requests")
            .then()
            .statusCode(400);
    }

    @Test
    void createRequest_FAILED_secondOpenAppointmentRequest_returns409() {
        proposeAppointment();
        given()
            .cookie(contractorCookie())
            .multiPart("request", appointmentRequest(twoSlots(), null), JSON_PART)
            .post(ORDER_MANAGEMENT_PATH + "/" + issueId + "/requests")
            .then()
            .statusCode(409);
    }

    @Test
    void appointmentFlow_SUCCESS_acceptDownloadAndCancel() {
        final JsonPath proposal = proposeAppointment();
        final String requestId = proposal.getString("issueRequestId");
        final String proposalId = proposal.getString("appointment.proposalId");
        final String slotId = proposal.getString("appointment.timeSlots[1].slotId");

        // tenant sees the proposal with its time slots
        given()
            .cookie(tenantCookie())
            .get(TENANT_ISSUES_PATH + "/" + issueId + "/requests")
            .then()
            .statusCode(200)
            .body("requests", hasSize(1))
            .body("requests[0].appointment.timeSlots", hasSize(2));

        // tenant accepts the second slot
        given()
            .cookie(tenantCookie())
            .multiPart("response", "{ \"selectedSlotId\":\"" + slotId + "\" }", JSON_PART)
            .post(TENANT_ISSUES_PATH + "/" + issueId + "/requests/" + requestId)
            .then()
            .statusCode(204);

        final String requested = "timelines.find { it.purpose == 'APPOINTMENT_REQUESTED' }";
        final String scheduled = "timelines.find { it.purpose == 'APPOINTMENT_SCHEDULED' }";
        final JsonPath tenantTimeline = given()
            .cookie(tenantCookie())
            .get(TENANT_ISSUES_PATH + "/" + issueId + "/timeline")
            .then()
            .statusCode(200)
            .body(requested + ".appointment.status", equalTo("PROPOSED"))
            .body(scheduled + ".appointment.status", equalTo("SCHEDULED"))
            .body(scheduled + ".appointment.selectedSlotId", equalTo(slotId))
            .body(scheduled + ".attachments", hasSize(1))
            .body(scheduled + ".attachments[0].contentType", equalTo("text/calendar"))
            .body(scheduled + ".appointment.proposalId", equalTo(proposalId))
            .body(scheduled + ".appointment.appointmentId", notNullValue())
            .extract().jsonPath();
        final String appointmentId = tenantTimeline.getString(scheduled + ".appointment.appointmentId");

        given()
            .cookie(tenantCookie())
            .get(tenantTimeline.getString(scheduled + ".attachments[0].downloadUrl"))
            .then()
            .statusCode(200)
            .body(containsString("UID:" + appointmentId + "@remsfal.de"))
            .body(containsString("METHOD:PUBLISH"));

        final JsonPath contractorTimeline = given()
            .cookie(contractorCookie())
            .get(ORDER_MANAGEMENT_PATH + "/" + issueId + "/timeline")
            .then()
            .statusCode(200)
            .body(scheduled + ".attachments", hasSize(1))
            .extract().jsonPath();

        given()
            .cookie(contractorCookie())
            .get(contractorTimeline.getString(scheduled + ".attachments[0].downloadUrl"))
            .then()
            .statusCode(200)
            .body(containsString("STATUS:CONFIRMED"));

        // contractor cancels the appointment
        given()
            .cookie(contractorCookie())
            .contentType(ContentType.JSON)
            .body("{ \"reason\":\"Krankheit\" }")
            .post(ORDER_MANAGEMENT_PATH + "/" + issueId + "/appointments/" + appointmentId + "/cancellation")
            .then()
            .statusCode(204);

        final String cancelled = "timelines.find { it.purpose == 'APPOINTMENT_CANCELLED' }";
        final JsonPath afterCancel = given()
            .cookie(tenantCookie())
            .get(TENANT_ISSUES_PATH + "/" + issueId + "/timeline")
            .then()
            .statusCode(200)
            .body(cancelled + ".message", equalTo("Krankheit"))
            .body(cancelled + ".appointment.status", equalTo("CANCELLED"))
            .body(cancelled + ".appointment.sequence", equalTo(1))
            .extract().jsonPath();

        given()
            .cookie(tenantCookie())
            .get(afterCancel.getString(cancelled + ".attachments[0].downloadUrl"))
            .then()
            .statusCode(200)
            .body(containsString("METHOD:CANCEL"));
    }

    @Test
    void cancelAppointment_FAILED_missingReason_returns400() {
        given()
            .cookie(contractorCookie())
            .contentType(ContentType.JSON)
            .body("{ }")
            .post(ORDER_MANAGEMENT_PATH + "/" + issueId + "/appointments/" + UUID.randomUUID() + "/cancellation")
            .then()
            .statusCode(400);
    }

    @Test
    void cancelAppointment_FAILED_unknownAppointment_returns404() {
        given()
            .cookie(contractorCookie())
            .contentType(ContentType.JSON)
            .body("{ \"reason\":\"Krankheit\" }")
            .post(ORDER_MANAGEMENT_PATH + "/" + issueId + "/appointments/" + UUID.randomUUID() + "/cancellation")
            .then()
            .statusCode(404);
    }

    @Test
    void answerRequest_FAILED_rejectWithoutReason_returns400() {
        final String requestId = proposeAppointment().getString("issueRequestId");
        given()
            .cookie(tenantCookie())
            .multiPart("response", "{ }", JSON_PART)
            .post(TENANT_ISSUES_PATH + "/" + issueId + "/requests/" + requestId)
            .then()
            .statusCode(400);
    }

}
