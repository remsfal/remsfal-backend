package de.remsfal.ticketing.boundary.contractor;

import static io.restassured.RestAssured.given;
import io.restassured.http.Cookie;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.datastax.oss.quarkus.test.CassandraTestResource;

import de.remsfal.ticketing.AbstractTicketingTest;
import de.remsfal.ticketing.TicketingTestData;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;

@QuarkusTest
    @QuarkusTestResource(CassandraTestResource.class)
    class OrderBillingResourceTest extends AbstractTicketingTest {

        static final String ISSUE_BASE_PATH = "/ticketing/v1/issues";
        static final String QUOTATION_REQUEST_PATH = "/ticketing/v1/order-management/quotation-requests";
        static final String ORDER_PLACEMENT_PATH = "/ticketing/v1/order-management/order-placements";

        private static final UUID ORGANIZATION_ID = TicketingTestData.ORGANIZATION_ID;

        private final UUID contractorUserId = UUID.randomUUID();

        private Cookie contractorCookie() {
            return buildCookie(contractorUserId, "contractor@test.com", "Contractor",
                               Map.of(), Map.of(ORGANIZATION_ID.toString(), "MANAGER"), Map.of());
        }

        private static String billingPath(final String placementId) {
            return ORDER_PLACEMENT_PATH + "/" + placementId + "/billing";
        }

        private static String validBillingJson() {
            return "{ \"invoiceNumber\":\"RE-2026-0042\","
                + "\"invoiceDate\":\"2026-12-01T00:00:00Z\","
                + "\"netAmount\":100.0,"
                + "\"grossAmount\":119.0,"
                + "\"currency\":\"EUR\","
                + "\"earlyPaymentDiscount\":2.0"
                + "}";
        }

        /**
     * Creates an issue, requests and submits a quotation and places the order. Returns the placement id.
     */
        private String placeOrder() {
            final String issueId = given()
                .when()
                .cookie(buildManagerCookie(TicketingTestData.MANAGER_PROJECT_ROLES))
                .contentType(ContentType.JSON)
                .body("{ \"projectId\":\"" + TicketingTestData.PROJECT_ID + "\","
                      + "\"title\":\"" + TicketingTestData.ISSUE_TITLE + "\","
                      + "\"type\":\"TASK\","
                      + "\"visibleToTenants\":false"
                      + "}")
                .post(ISSUE_BASE_PATH)
                .then()
                .statusCode(201)
                .extract().path("id");

            given()
                .when()
                .cookie(buildManagerCookie(TicketingTestData.MANAGER_PROJECT_ROLES))
                .contentType(ContentType.JSON)
                .body("{ \"contractors\":[{\"id\":\"" + UUID.randomUUID()
                      + "\",\"name\":\"Test Betrieb\",\"organizationId\":\"" + ORGANIZATION_ID + "\"}] }")
                .post(ISSUE_BASE_PATH + "/" + issueId + "/quotation-request")
                .then()
                .statusCode(201);

            final String requestId = given()
                .when()
                .cookie(contractorCookie())
                .get(QUOTATION_REQUEST_PATH)
                .then()
                .statusCode(200)
                .extract().path("items[0].id");

            final String quotationId = given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body("{ \"status\":\"VALID\" }")
                .post(QUOTATION_REQUEST_PATH + "/" + requestId + "/quotation")
                .then()
                .statusCode(200)
                .extract().path("id");

            given()
                .when()
                .cookie(buildManagerCookie(TicketingTestData.MANAGER_PROJECT_ROLES))
                .post(ISSUE_BASE_PATH + "/" + issueId + "/quotations/" + quotationId + "/orders")
                .then()
                .statusCode(201);

            return given()
                .when()
                .cookie(contractorCookie())
                .get(ORDER_PLACEMENT_PATH)
                .then()
                .statusCode(200)
                .body("items", hasSize(1))
                .extract().path("items[0].id");
        }

        /**
     * Places an order and confirms it as contractor. Returns the placement id.
     */
        private String placeAndConfirmOrder() {
            final String placementId = placeOrder();
            given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body("{ \"status\":\"CONFIRMED\" }")
                .patch(ORDER_PLACEMENT_PATH + "/" + placementId)
                .then()
                .statusCode(200);
            return placementId;
        }

        @Test
        void createOrderBilling_SUCCESS_placementIsCompleted() {
            final String placementId = placeAndConfirmOrder();

            given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body(validBillingJson())
                .post(billingPath(placementId))
                .then()
                .statusCode(201)
                .header("Location", endsWith(billingPath(placementId)))
                .body("id", notNullValue())
                .body("placementId", equalTo(placementId))
                .body("organizationId", equalTo(ORGANIZATION_ID.toString()))
                .body("invoiceNumber", equalTo("RE-2026-0042"))
                .body("currency", equalTo("EUR"))
                .body("billingStatus", equalTo("PAYMENT_EXPECTED"));

            given()
                .when()
                .cookie(contractorCookie())
                .get(ORDER_PLACEMENT_PATH + "/" + placementId)
                .then()
                .statusCode(200)
                .body("status", equalTo("COMPLETED"));
        }

        @Test
        void createOrderBilling_FAILED_alreadyBilled() {
            final String placementId = placeAndConfirmOrder();
            given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body(validBillingJson())
                .post(billingPath(placementId))
                .then()
                .statusCode(201);

            // the placement is COMPLETED now, so a second billing is rejected
            given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body(validBillingJson())
                .post(billingPath(placementId))
                .then()
                .statusCode(409);
        }

        @Test
        void createOrderBilling_FAILED_placementNotConfirmed() {
            final String placementId = placeOrder();

            given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body(validBillingJson())
                .post(billingPath(placementId))
                .then()
                .statusCode(409);

            given()
                .when()
                .cookie(contractorCookie())
                .get(ORDER_PLACEMENT_PATH + "/" + placementId)
                .then()
                .statusCode(200)
                .body("status", equalTo("PLACED"));
        }

        @Test
        void createOrderBilling_FAILED_missingInvoiceNumber() {
            final String placementId = placeAndConfirmOrder();

            given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body("{ \"invoiceDate\":\"2026-12-01T00:00:00Z\","
                      + "\"netAmount\":100.0,\"grossAmount\":119.0,\"currency\":\"EUR\" }")
                .post(billingPath(placementId))
                .then()
                .statusCode(400);
        }

        @Test
        void createOrderBilling_FAILED_grossLowerThanNet() {
            final String placementId = placeAndConfirmOrder();

            given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body("{ \"invoiceNumber\":\"RE-2026-0042\",\"invoiceDate\":\"2026-12-01T00:00:00Z\","
                      + "\"netAmount\":119.0,\"grossAmount\":100.0,\"currency\":\"EUR\" }")
                .post(billingPath(placementId))
                .then()
                .statusCode(400);
        }

        @Test
        void createOrderBilling_FAILED_serverManagedFieldInBody() {
            final String placementId = placeAndConfirmOrder();

            given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body("{ \"id\":\"" + UUID.randomUUID() + "\","
                      + "\"invoiceNumber\":\"RE-2026-0042\",\"invoiceDate\":\"2026-12-01T00:00:00Z\","
                      + "\"netAmount\":100.0,\"grossAmount\":119.0,\"currency\":\"EUR\" }")
                .post(billingPath(placementId))
                .then()
                .statusCode(400);
        }

        @Test
        void createOrderBilling_FAILED_unknownInvoiceDocument() {
            final String placementId = placeAndConfirmOrder();

            given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body("{ \"invoiceNumber\":\"RE-2026-0042\",\"invoiceDate\":\"2026-12-01T00:00:00Z\","
                      + "\"netAmount\":100.0,\"grossAmount\":119.0,\"currency\":\"EUR\","
                      + "\"invoiceDocumentId\":\"" + UUID.randomUUID() + "\" }")
                .post(billingPath(placementId))
                .then()
                .statusCode(404);
        }

        @Test
        void createOrderBilling_FAILED_otherOrganization() {
            final String placementId = placeAndConfirmOrder();

            given()
                .when()
                .cookie(buildCookie(UUID.randomUUID(), "other@test.com", "Other Contractor",
                                    Map.of(), Map.of(UUID.randomUUID().toString(), "MANAGER"), Map.of()))
                .contentType(ContentType.JSON)
                .body(validBillingJson())
                .post(billingPath(placementId))
                .then()
                .statusCode(404);
        }

        @Test
        void createOrderBilling_FAILED_noOrgRole() {
            given()
                .when()
                .cookie(buildCookie(UUID.randomUUID(), "noorg@test.com", "No Org",
                                    Map.of(), Map.of(), Map.of()))
                .contentType(ContentType.JSON)
                .body(validBillingJson())
                .post(billingPath(UUID.randomUUID().toString()))
                .then()
                .statusCode(403);
        }

        @Test
        void createOrderBilling_FAILED_noAuthentication() {
            given()
                .when()
                .contentType(ContentType.JSON)
                .body(validBillingJson())
                .post(billingPath(UUID.randomUUID().toString()))
                .then()
                .statusCode(401);
        }
        
        @Test
        void getOrderBilling_SUCCESS_afterSubmission() {
            final String placementId = placeAndConfirmOrder();
            final String billingId = given()
                .when()
                .cookie(contractorCookie())
                .contentType(ContentType.JSON)
                .body(validBillingJson())
                .post(billingPath(placementId))
                .then()
                .statusCode(201)
                .extract().path("id");

            given()
                .when()
                .cookie(contractorCookie())
                .get(billingPath(placementId))
                .then()
                .statusCode(200)
                .body("id", equalTo(billingId))
                .body("placementId", equalTo(placementId))
                .body("invoiceNumber", equalTo("RE-2026-0042"));
        }

        @Test
        void getOrderBilling_FAILED_notBilledYet() {
            final String placementId = placeAndConfirmOrder();

            given()
                .when()
                .cookie(contractorCookie())
                .get(billingPath(placementId))
                .then()
                .statusCode(404);
        }

    }
