package de.remsfal.notification.boundary;

import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.vertx.ext.mail.MailMessage;
import jakarta.ws.rs.core.Response.Status;
import org.junit.jupiter.api.Test;

import de.remsfal.test.AbstractTest;
import jakarta.inject.Inject;

import org.junit.jupiter.api.BeforeEach;

import java.util.List;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTest
class MailingResourceTest extends AbstractTest {

    static final String BASE_PATH = "/notification/test";

    @Inject
    MockMailbox mailbox;

    @BeforeEach
    void init() {
        mailbox.clear();
    }

    @Test
    void shouldFail_whenMissingRecipient() {
        given()
                .queryParam("name", "NoRecipient")
                .when()
                .get(BASE_PATH)
                .then()
                .statusCode(Status.BAD_REQUEST.getStatusCode());
    }

    @Test
    void testTextMail() {
        // call a REST endpoint that sends email
        given()
                .queryParam("to", "test@example.com")
                .queryParam("name", "TestUser")
                .queryParam("template", "new-membership")
                .queryParam("link", "https://remsfal.de")
                .when()
                .get(BASE_PATH)
                .then()
                .statusCode(Status.ACCEPTED.getStatusCode());

        // verify that it was sent: welcome, new-membership, new-employment and
        // additional-email-verification and login-code, each in English and German
        List<MailMessage> sent = mailbox. getMailMessagesSentTo("test@example.com");
        assertEquals(10, sent.size());
        MailMessage actual = sent.get(2);
        assertTrue(actual.getHtml().contains("You have been added to the project Test Project."));
        assertEquals("You’ve been added to a new project", actual.getSubject());
        assertEquals(10, mailbox.getTotalMessagesSent());
    }

    @Test
    void testLoginCodeEmail() {
        given()
                .queryParam("to", "login@example.com")
                .when()
                .get(BASE_PATH + "/login-code")
                .then()
                .statusCode(Status.ACCEPTED.getStatusCode());

        List<MailMessage> sent = mailbox.getMailMessagesSentTo("login@example.com");
        assertEquals(2, sent.size());
        assertEquals("Your REMSFAL login code", sent.get(0).getSubject());
        assertTrue(sent.get(0).getHtml().contains("12345678"));
        assertTrue(sent.get(0).getHtml().contains("valid for 15 minutes"));
        assertEquals("Ihr Anmeldecode für REMSFAL", sent.get(1).getSubject());
        assertTrue(sent.get(1).getHtml().contains("12345678"));
        assertTrue(sent.get(1).getHtml().contains("15 Minuten gültig"));
    }

    @Test
    void testNewEmploymentEmail() {
        given()
                .queryParam("to", "employment@example.com")
                .when()
                .get(BASE_PATH + "/new-employment")
                .then()
                .statusCode(Status.ACCEPTED.getStatusCode());

        List<MailMessage> sent = mailbox.getMailMessagesSentTo("employment@example.com");
        assertEquals(2, sent.size());
        assertEquals(2, mailbox.getTotalMessagesSent());
    }

    @Test
    void testAdditionalEmailVerificationEmail() {
        given()
                .queryParam("to", "verify@example.com")
                .when()
                .get(BASE_PATH + "/additional-email-verification")
                .then()
                .statusCode(Status.ACCEPTED.getStatusCode());

        List<MailMessage> sent = mailbox.getMailMessagesSentTo("verify@example.com");
        assertEquals(2, sent.size());
        assertEquals(2, mailbox.getTotalMessagesSent());
    }

    @Test
    void testIssueAssignedEmail() {
        assertIssueEmailSent("/issue-assigned", "assigned@example.com", "[Issue Assigned] Test Issue Title");
    }

    @Test
    void testIssueCreatedEmail() {
        assertIssueEmailSent("/issue-created", "created@example.com", "[Issue Created] Test Issue Title");
    }

    @Test
    void testIssueUpdatedEmail() {
        assertIssueEmailSent("/issue-updated", "updated@example.com", "[Issue Updated] Test Issue Title");
    }

    @Test
    void testQuotationRequestCreatedEmail() {
        given()
                .queryParam("to", "quotation@example.com")
                .when()
                .get(BASE_PATH + "/quotation-request-created")
                .then()
                .statusCode(Status.ACCEPTED.getStatusCode());

        List<MailMessage> sent = mailbox.getMailMessagesSentTo("quotation@example.com");
        assertEquals(2, sent.size());
        MailMessage english = sent.get(0);
        assertEquals("New Quotation Request: Test Issue Title", english.getSubject());
        assertTrue(english.getHtml().contains("Dear Max Mustermann"));
        assertTrue(english.getHtml().contains("Test Project"));
        assertTrue(english.getHtml().contains("Scope of Work"));
        assertTrue(english.getHtml().contains("Replace the radiator in the living room"));
        assertTrue(english.getHtml().contains("Test Street 1, 10115 Berlin"));
        assertTrue(english.getHtml().contains("Apartment 3 (second floor left)"));
        assertTrue(english.getHtml().contains("actor@example.com"));
        assertTrue(english.getHtml().contains("/contractor/orders/5505b407-d8a7-41a7-848c-77eff4c9fc81"));
        MailMessage german = sent.get(1);
        assertEquals("Neue Angebotsanfrage: Test Issue Title", german.getSubject());
        assertTrue(german.getHtml().contains("Leistungsumfang"));
        assertEquals(2, mailbox.getTotalMessagesSent());
    }

    @Test
    void testOrderPlacedEmail() {
        given()
                .queryParam("to", "order@example.com")
                .when()
                .get(BASE_PATH + "/order-placed")
                .then()
                .statusCode(Status.ACCEPTED.getStatusCode());

        List<MailMessage> sent = mailbox.getMailMessagesSentTo("order@example.com");
        assertEquals(2, sent.size());
        MailMessage english = sent.get(0);
        assertEquals("New Order Placed: Test Issue Title", english.getSubject());
        assertTrue(english.getHtml().contains("Test Street 1, 10115 Berlin"));
        assertTrue(english.getHtml().contains("actor@example.com"));
        assertFalse(english.getHtml().contains("Replace the radiator in the living room"));
        MailMessage german = sent.get(1);
        assertEquals("Neuer Auftrag erteilt: Test Issue Title", german.getSubject());
        assertTrue(german.getHtml().contains("Leistungsort"));
        assertEquals(2, mailbox.getTotalMessagesSent());
    }

    private void assertIssueEmailSent(String endpoint, String email, String expectedSubject) {
        given()
                .queryParam("to", email)
                .when()
                .get(BASE_PATH + endpoint)
                .then()
                .statusCode(Status.ACCEPTED.getStatusCode());

        List<MailMessage> sent = mailbox.getMailMessagesSentTo(email);
        assertEquals(1, sent.size());

        MailMessage actual = sent.get(0);
        assertTrue(actual.getHtml().contains("Test Issue Title"));
        assertTrue(actual.getHtml().contains("Test Project"));
        assertTrue(actual.getHtml().contains("OPEN"));
        assertEquals(expectedSubject, actual.getSubject());
        assertEquals(1, mailbox.getTotalMessagesSent());
    }

    @Test
    void testIssueAssignedEmail_HandlesNullRecipientName() {
        given()
                .queryParam("to", "noname@example.com")
                .when()
                .get(BASE_PATH + "/issue-assigned")
                .then()
                .statusCode(Status.ACCEPTED.getStatusCode());

        List<MailMessage> sent = mailbox.getMailMessagesSentTo("noname@example.com");
        assertEquals(1, sent.size());
        
        MailMessage actual = sent.get(0);
        // With no first/last name set, the name falls back to the recipient's email address
        assertTrue(actual.getHtml().contains("Dear noname@example.com"));
        assertEquals(1, mailbox.getTotalMessagesSent());
    }
}