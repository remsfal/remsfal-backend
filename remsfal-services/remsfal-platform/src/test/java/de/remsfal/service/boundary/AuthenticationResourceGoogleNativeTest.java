package de.remsfal.service.boundary;

import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

import de.remsfal.common.authentication.UnauthorizedException;
import de.remsfal.service.boundary.authentication.ExternalIdentity;
import de.remsfal.service.boundary.authentication.GoogleAuthenticator;
import de.remsfal.service.entity.dto.UserIdentityEntity.IdentityProvider;
import de.remsfal.test.TestData;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.core.Response.Status;

/**
 * Native Google login of the mobile apps via {@code POST /api/v1/authentication/token} with {@code app_id=google}.
 * The token verification itself is covered by {@code GoogleAuthenticatorTest}.
 */
@QuarkusTest
class AuthenticationResourceGoogleNativeTest extends AbstractResourceTest {

    static final String BASE_PATH = "/api/v1/authentication";

    static final String ID_TOKEN = "anyGoogleIdToken";

    static final String NONCE = "rawNonceOfTheApp";

    @InjectMock
    GoogleAuthenticator authenticator;

    private void mockGoogleIdentity(final String subject, final boolean emailVerified) {
        when(authenticator.authenticateNative(ID_TOKEN, NONCE))
            .thenReturn(new ExternalIdentity(IdentityProvider.GOOGLE, subject, TestData.USER_EMAIL_1,
                emailVerified));
    }

    private long countUsers() {
        return entityManager
            .createQuery("SELECT count(user) FROM UserEntity user where user.email = :email", Long.class)
            .setParameter("email", TestData.USER_EMAIL_1)
            .getSingleResult();
    }

    private long countGoogleIdentities(final String subject) {
        return entityManager
            .createQuery("SELECT count(i) FROM UserIdentityEntity i "
                + "WHERE i.provider = :provider AND i.subject = :subject", Long.class)
            .setParameter("provider", IdentityProvider.GOOGLE)
            .setParameter("subject", subject)
            .getSingleResult();
    }

    @Test
    void token_SUCCESS_userIsCreatedAndCookiesAreSet() {
        mockGoogleIdentity(TestData.USER_TOKEN_1, true);
        assertEquals(0, countUsers());

        given()
            .formParam("app_id", "google")
            .formParam("app_token", ID_TOKEN)
            .formParam("nonce", NONCE)
            .when().post(BASE_PATH + "/token")
            .then()
            .statusCode(Status.NO_CONTENT.getStatusCode())
            .cookie("remsfal_access_token", Matchers.notNullValue())
            .cookie("remsfal_refresh_token", Matchers.notNullValue());

        assertEquals(1, countUsers());
        assertEquals(1, countGoogleIdentities(TestData.USER_TOKEN_1));
    }

    @Test
    void token_SUCCESS_linksNewIdentityToExistingUserByVerifiedEmail() {
        setupTestUsers();
        mockGoogleIdentity("anotherGoogleSubject", true);

        given()
            .formParam("app_id", "google")
            .formParam("app_token", ID_TOKEN)
            .formParam("nonce", NONCE)
            .when().post(BASE_PATH + "/token")
            .then()
            .statusCode(Status.NO_CONTENT.getStatusCode());

        assertEquals(1, countUsers());
        assertEquals(1, countGoogleIdentities("anotherGoogleSubject"));
    }

    @Test
    void token_FAILED_invalidIdTokenCreatesNoUser() {
        when(authenticator.authenticateNative(any(), any()))
            .thenThrow(new UnauthorizedException("ID token was issued for a different client"));

        given()
            .formParam("app_id", "google")
            .formParam("app_token", ID_TOKEN)
            .formParam("nonce", NONCE)
            .when().post(BASE_PATH + "/token")
            .then()
            .statusCode(Status.UNAUTHORIZED.getStatusCode())
            .header("Set-Cookie", Matchers.nullValue());

        assertEquals(0, countUsers());
    }

    @Test
    void token_FAILED_withoutNonceCreatesNoUser() {
        when(authenticator.authenticateNative(ID_TOKEN, null))
            .thenThrow(new UnauthorizedException("Missing nonce"));

        given()
            .formParam("app_id", "google")
            .formParam("app_token", ID_TOKEN)
            .when().post(BASE_PATH + "/token")
            .then()
            .statusCode(Status.UNAUTHORIZED.getStatusCode())
            .header("Set-Cookie", Matchers.nullValue());

        assertEquals(0, countUsers());
    }

}
