package de.remsfal.ticketing.boundary;

import static io.restassured.RestAssured.given;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.ws.rs.core.MediaType;

import org.junit.jupiter.api.Test;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.http.Cookie;

import com.datastax.oss.quarkus.test.CassandraTestResource;

import de.remsfal.ticketing.AbstractTicketingTest;
import de.remsfal.ticketing.TicketingTestData;

/**
 * Read-only projects (claim {@code read_only_projects}): write requests of managers, tenants and contractors are
 * rejected with 403, read requests still work.
 */
@QuarkusTest
@QuarkusTestResource(CassandraTestResource.class)
class ReadOnlyProjectFilterTest extends AbstractTicketingTest {

    private static final String ISSUES_PATH = "/ticketing/v1/issues";
    private static final String TENANT_ISSUES_PATH = "/ticketing/v1/tenant-relations/issues";
    private static final String QUOTATION_REQUESTS_PATH = "/ticketing/v1/order-management/quotation-requests";
    private static final String ORDER_PLACEMENTS_PATH = "/ticketing/v1/order-management/order-placements";

    private static final UUID PROJECT_ID = TicketingTestData.PROJECT_ID;
    private static final UUID ORGANIZATION_ID = TicketingTestData.ORGANIZATION_ID;
    private static final UUID CONTRACTOR_USER_ID = UUID.randomUUID();

    @Test
    void manager_updateIssue_isRejected_readIsAllowed() {
        final String issueId = createIssue();

        given()
            .cookie(manager(Set.of(PROJECT_ID)))
            .contentType(ContentType.JSON)
            .body("{ \"title\":\"Changed\" }")
            .patch(ISSUES_PATH + "/" + issueId)
            .then()
            .statusCode(403);
        given()
            .cookie(manager(Set.of(PROJECT_ID)))
            .delete(ISSUES_PATH + "/" + issueId)
            .then()
            .statusCode(403);
        given()
            .cookie(manager(Set.of(PROJECT_ID)))
            .contentType(ContentType.JSON)
            .body("{ \"message\":\"Hallo\" }")
            .post(ISSUES_PATH + "/" + issueId + "/chat")
            .then()
            .statusCode(403);
        given()
            .cookie(manager(Set.of(PROJECT_ID)))
            .get(ISSUES_PATH + "/" + issueId)
            .then()
            .statusCode(200);
    }

    @Test
    void manager_otherReadOnlyProject_isAllowed() {
        final String issueId = createIssue();

        given()
            .cookie(manager(Set.of(TicketingTestData.PROJECT_ID_2)))
            .contentType(ContentType.JSON)
            .body("{ \"title\":\"Changed\" }")
            .patch(ISSUES_PATH + "/" + issueId)
            .then()
            .statusCode(200);
    }

    @Test
    void manager_createIssue_isRejected() {
        given()
            .cookie(manager(Set.of(PROJECT_ID)))
            .contentType(ContentType.JSON)
            .body(issueJson())
            .post(ISSUES_PATH)
            .then()
            .statusCode(403);
    }

    @Test
    void tenant_createIssue_isRejected() {
        final String issueJson = "{ \"agreementId\":\"" + TicketingTestData.AGREEMENT_ID + "\","
            + "\"title\":\"" + TicketingTestData.ISSUE_TITLE_3 + "\","
            + "\"type\":\"DEFECT\","
            + "\"category\":\"WATER_DAMAGE\","
            + "\"description\":\"" + TicketingTestData.ISSUE_DESCRIPTION_3 + "\""
            + "}";

        given()
            .cookie(tenant(Set.of(PROJECT_ID)))
            .multiPart("issue", issueJson, MediaType.APPLICATION_JSON_TYPE.withCharset("UTF-8").toString())
            .post(TENANT_ISSUES_PATH)
            .then()
            .statusCode(403);
    }

    @Test
    void tenant_closeIssue_isRejected() {
        final String issueJson = "{ \"agreementId\":\"" + TicketingTestData.AGREEMENT_ID + "\","
            + "\"title\":\"" + TicketingTestData.ISSUE_TITLE_3 + "\","
            + "\"type\":\"DEFECT\","
            + "\"category\":\"WATER_DAMAGE\","
            + "\"description\":\"" + TicketingTestData.ISSUE_DESCRIPTION_3 + "\""
            + "}";
        final String issueId = given()
            .cookie(tenant(Set.of()))
            .multiPart("issue", issueJson, MediaType.APPLICATION_JSON_TYPE.withCharset("UTF-8").toString())
            .post(TENANT_ISSUES_PATH)
            .then()
            .statusCode(201)
            .extract().path("id");

        given()
            .cookie(tenant(Set.of(PROJECT_ID)))
            .delete(TENANT_ISSUES_PATH + "/" + issueId)
            .then()
            .statusCode(403);
        given()
            .cookie(tenant(Set.of(PROJECT_ID)))
            .get(TENANT_ISSUES_PATH + "/" + issueId)
            .then()
            .statusCode(200);
    }

    @Test
    void contractor_updateQuotationRequestAndCreateQuotation_areRejected() {
        final String requestId = createQuotationRequest();

        given()
            .cookie(contractor(Set.of(PROJECT_ID)))
            .contentType(ContentType.JSON)
            .body("{ \"status\":\"REJECTED\" }")
            .patch(QUOTATION_REQUESTS_PATH + "/" + requestId)
            .then()
            .statusCode(403);
        given()
            .cookie(contractor(Set.of(PROJECT_ID)))
            .contentType(ContentType.JSON)
            .body("{ \"status\":\"VALID\" }")
            .post(QUOTATION_REQUESTS_PATH + "/" + requestId + "/quotation")
            .then()
            .statusCode(403);
        given()
            .cookie(contractor(Set.of(PROJECT_ID)))
            .get(QUOTATION_REQUESTS_PATH)
            .then()
            .statusCode(200);
    }

    @Test
    void contractor_updateOrderPlacement_isRejected() {
        final String requestId = createQuotationRequest();
        final String quotationId = given()
            .cookie(contractor(Set.of()))
            .contentType(ContentType.JSON)
            .body("{ \"status\":\"VALID\" }")
            .post(QUOTATION_REQUESTS_PATH + "/" + requestId + "/quotation")
            .then()
            .statusCode(200)
            .extract().path("id");
        final String issueId = given()
            .cookie(contractor(Set.of()))
            .get(QUOTATION_REQUESTS_PATH)
            .then()
            .statusCode(200)
            .extract().path("items[0].issueId");
        given()
            .cookie(manager(Set.of()))
            .post(ISSUES_PATH + "/" + issueId + "/quotations/" + quotationId + "/orders")
            .then()
            .statusCode(201);
        final String placementId = given()
            .cookie(contractor(Set.of()))
            .get(ORDER_PLACEMENTS_PATH)
            .then()
            .statusCode(200)
            .extract().path("items[0].id");

        given()
            .cookie(contractor(Set.of(PROJECT_ID)))
            .contentType(ContentType.JSON)
            .body("{ \"status\":\"CONFIRMED\" }")
            .patch(ORDER_PLACEMENTS_PATH + "/" + placementId)
            .then()
            .statusCode(403);
        given()
            .cookie(contractor(Set.of()))
            .contentType(ContentType.JSON)
            .body("{ \"status\":\"CONFIRMED\" }")
            .patch(ORDER_PLACEMENTS_PATH + "/" + placementId)
            .then()
            .statusCode(200);
    }

    private String createIssue() {
        return given()
            .cookie(manager(Set.of()))
            .contentType(ContentType.JSON)
            .body(issueJson())
            .post(ISSUES_PATH)
            .then()
            .statusCode(201)
            .extract().path("id");
    }

    private String createQuotationRequest() {
        final String issueId = createIssue();
        given()
            .cookie(manager(Set.of()))
            .contentType(ContentType.JSON)
            .body("{ \"contractors\":[{\"id\":\"" + UUID.randomUUID()
                + "\",\"name\":\"Test Betrieb\",\"organizationId\":\"" + ORGANIZATION_ID + "\"}] }")
            .post(ISSUES_PATH + "/" + issueId + "/quotation-request")
            .then()
            .statusCode(201);
        return given()
            .cookie(contractor(Set.of()))
            .get(QUOTATION_REQUESTS_PATH)
            .then()
            .statusCode(200)
            .extract().path("items[0].id");
    }

    private static String issueJson() {
        return "{ \"projectId\":\"" + PROJECT_ID + "\","
            + "\"title\":\"" + TicketingTestData.ISSUE_TITLE + "\","
            + "\"type\":\"TASK\","
            + "\"visibleToTenants\":true"
            + "}";
    }

    private Cookie manager(final Set<UUID> readOnlyProjects) {
        return buildCookie(TicketingTestData.USER_ID, TicketingTestData.USER_EMAIL, TicketingTestData.USER_NAME,
            TicketingTestData.MANAGER_PROJECT_ROLES, Map.of(), Map.of(), readOnlyProjects);
    }

    private Cookie tenant(final Set<UUID> readOnlyProjects) {
        return buildCookie(TicketingTestData.USER_ID, TicketingTestData.USER_EMAIL, TicketingTestData.USER_NAME,
            Map.of(), Map.of(), TicketingTestData.TENANT_PROJECT_ROLES, readOnlyProjects);
    }

    private Cookie contractor(final Set<UUID> readOnlyProjects) {
        return buildCookie(CONTRACTOR_USER_ID, "contractor@test.com", "Contractor", Map.of(),
            Map.of(ORGANIZATION_ID.toString(), "MANAGER"), Map.of(), readOnlyProjects);
    }

}
