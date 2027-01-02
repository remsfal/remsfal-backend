package de.remsfal.service.boundary;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.matcher.RestAssuredMatchers;
import io.restassured.response.ExtractableResponse;
import io.restassured.response.Response;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

import de.remsfal.common.authentication.KeyLoader;
import de.remsfal.service.boundary.authentication.OAuthStateManager;
import de.remsfal.test.TestData;

import static io.restassured.RestAssured.given;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import jakarta.ws.rs.core.Response.Status;

import java.math.BigInteger;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.interfaces.RSAPublicKey;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

@QuarkusTest
class AuthenticationResourceTest extends AbstractResourceTest {

    static final String BASE_PATH = "/api/v1/authentication";

    static final String REDIRECT_URI_URL =
        "http%3A%2F%2Flocalhost%3A8081%2Fapi%2Fv1%2Fauthentication%2Fsession%2Fgoogle";

    static final String APPLE_REDIRECT_URI_URL =
        "http%3A%2F%2Flocalhost%3A8081%2Fapi%2Fv1%2Fauthentication%2Fsession%2Fapple";

    /**
     * Asserts that the state parameter of the redirect carries the route and a nonce matching the state cookie.
     */
    private static void assertStateCarriesRoute(final ExtractableResponse<Response> response, final String route) {
        final String location = response.header("location");
        final String state = Arrays.stream(URI.create(location).getRawQuery().split("&"))
            .filter(param -> param.startsWith("state="))
            .map(param -> URLDecoder.decode(param.substring("state=".length()), StandardCharsets.UTF_8))
            .findFirst()
            .orElseThrow();
        final String[] parts = state.split("\\.", 2);
        assertEquals(response.cookie(OAuthStateManager.STATE_COOKIE_NAME), parts[0]);
        assertEquals(route, new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
    }

    @Test
    void login_SUCCESS_userIsRedirected() {
        final ExtractableResponse<Response> response = given()
            .redirects().follow(false)
            .when().get(BASE_PATH + "/login/google")
            .then()
            .statusCode(Status.FOUND.getStatusCode())
            .header("location", Matchers.startsWith("https://accounts.google.com/o/oauth2/auth?"))
            .header("location", Matchers.containsString("response_type=code"))
            .header("location", Matchers.containsString("client_id="))
            .header("location", Matchers.containsString("redirect_uri="))
            .header("location", Matchers.containsString(REDIRECT_URI_URL))
            .header("location", Matchers.containsString("scope=openid+email"))
            .cookie(OAuthStateManager.STATE_COOKIE_NAME, RestAssuredMatchers.detailedCookie()
                .path("/api/v1/authentication")
                .sameSite("Lax")
                .httpOnly(true)
                .secured(true)
                .maxAge(60 * 10))
            .extract();
        assertStateCarriesRoute(response, "/");
    }

    @Test
    void loginWithGoogle_SUCCESS_userIsRedirected() {
        final ExtractableResponse<Response> response = given()
            .queryParam("route", "/projects")
            .redirects().follow(false)
            .when().get(BASE_PATH + "/login/google")
            .then()
            .statusCode(Status.FOUND.getStatusCode())
            .header("location", Matchers.startsWith("https://accounts.google.com/o/oauth2/auth?"))
            .header("location", Matchers.containsString(REDIRECT_URI_URL))
            .cookie(OAuthStateManager.STATE_COOKIE_NAME, Matchers.notNullValue())
            .extract();
        assertStateCarriesRoute(response, "/projects");
    }

    @Test
    void login_SUCCESS_userProvidesState() {
        final String route = "/my/callback/route";

        final ExtractableResponse<Response> response = given()
            .queryParam("route", route)
            .redirects().follow(false)
            .when().get(BASE_PATH + "/login/google")
            .then()
            .statusCode(Status.FOUND.getStatusCode())
            .header("location", Matchers.startsWith("https://accounts.google.com/o/oauth2/auth?"))
            .header("location", Matchers.containsString(REDIRECT_URI_URL))
            .extract();
        assertStateCarriesRoute(response, route);
    }

    @Test
    void login_SUCCESS_unsafeRouteIsReplaced() {
        final ExtractableResponse<Response> response = given()
            .queryParam("route", "https://evil.example.org")
            .redirects().follow(false)
            .when().get(BASE_PATH + "/login/google")
            .then()
            .statusCode(Status.FOUND.getStatusCode())
            .extract();
        assertStateCarriesRoute(response, "/");
    }

    @Test
    void login_SUCCESS_proxyConfiguration() {
        final String proxyRedirectUri = REDIRECT_URI_URL
            .replace("localhost", "example.org")
            .replace("8081", "8899");

        given()
            .redirects().follow(false)
            .when()
            .header("X-Forwarded-Host", "example.org:8899")
            .get(BASE_PATH + "/login/google")
            .then()
            .statusCode(Status.FOUND.getStatusCode())
            .header("location", Matchers.startsWith("https://accounts.google.com/o/oauth2/auth?"))
            .header("location", Matchers.containsString("response_type=code"))
            .header("location", Matchers.containsString("client_id="))
            .header("location", Matchers.containsString("redirect_uri="))
            .header("location", Matchers.containsString(proxyRedirectUri))
            .header("location", Matchers.containsString("scope=openid+email"))
            .header("location", Matchers.containsString("state="));
    }

    @Test
    void loginWithApple_SUCCESS_userIsRedirected() {
        final ExtractableResponse<Response> response = given()
            .queryParam("route", "/projects")
            .redirects().follow(false)
            .when().get(BASE_PATH + "/login/apple")
            .then()
            .statusCode(Status.FOUND.getStatusCode())
            .header("location", Matchers.startsWith("https://appleid.apple.com/auth/authorize?"))
            .header("location", Matchers.containsString("response_type=code"))
            .header("location", Matchers.containsString("response_mode=form_post"))
            .header("location", Matchers.containsString("client_id=de.remsfal.test.web"))
            .header("location", Matchers.containsString(APPLE_REDIRECT_URI_URL))
            .header("location", Matchers.containsString("scope=name+email"))
            .header("location", Matchers.containsString("nonce="))
            .cookie(OAuthStateManager.STATE_COOKIE_NAME, RestAssuredMatchers.detailedCookie()
                .path("/api/v1/authentication")
                .sameSite("None")
                .httpOnly(true)
                .secured(true)
                .maxAge(60 * 10))
            .extract();
        assertStateCarriesRoute(response, "/projects");
        final String nonce = response.cookie(OAuthStateManager.STATE_COOKIE_NAME);
        assertTrue(response.header("location").contains("nonce=" + OAuthStateManager.hash(nonce)));
    }

    @Test
    void token_FAILED_appleTokenIsInvalid() {
        given()
            .formParam("app_id", "apple")
            .formParam("app_token", "not-a-jwt")
            .formParam("nonce", "anyNonce")
            .when().post(BASE_PATH + "/token")
            .then()
            .statusCode(Status.UNAUTHORIZED.getStatusCode());
    }

    @Test
    void token_FAILED_appleNonceIsMissing() {
        given()
            .formParam("app_id", "apple")
            .formParam("app_token", "not-a-jwt")
            .when().post(BASE_PATH + "/token")
            .then()
            .statusCode(Status.UNAUTHORIZED.getStatusCode());
    }

    @Test
    void token_FAILED_googleTokenIsMissing() {
        given()
            .formParam("app_id", "google")
            .when().post(BASE_PATH + "/token")
            .then()
            .statusCode(Status.UNAUTHORIZED.getStatusCode());
    }

    @Test
    void token_FAILED_googleTokenIsInvalid() {
        given()
            .formParam("app_id", "google")
            .formParam("app_token", "not-a-jwt")
            .when().post(BASE_PATH + "/token")
            .then()
            .statusCode(Status.UNAUTHORIZED.getStatusCode());
    }

    @Test
    void appleNotification_FAILED_invalidPayload() {
        given()
            .contentType(ContentType.JSON)
            .body("{\"payload\":\"not-a-jwt\"}")
            .when().post(BASE_PATH + "/notifications/apple")
            .then()
            .statusCode(Status.BAD_REQUEST.getStatusCode());
    }

    @Test
    void appleNotification_FAILED_missingPayload() {
        given()
            .contentType(ContentType.JSON)
            .body("{}")
            .when().post(BASE_PATH + "/notifications/apple")
            .then()
            .statusCode(Status.BAD_REQUEST.getStatusCode());
    }

    @Test
    void token_FAILED_notImplemented() {
        given()
            .formParam("app_id", "any-app")
            .formParam("dev_services", "true")
            .when().post(BASE_PATH + "/token")
            .then()
            .statusCode(Status.NOT_IMPLEMENTED.getStatusCode());
    }

    @Test
    void devLogin_FAILED_disabledByDefault() {
        given()
            .when().get(BASE_PATH + "/dev-login")
            .then()
            .statusCode(Status.NOT_FOUND.getStatusCode());
    }

    @Test
    void login_FAILED_parentDirectoryRelativePath() {
        given()
            .when().get(BASE_PATH + "/login/../../user")
            .then()
            .statusCode(Status.NOT_FOUND.getStatusCode());
    }

    @Test
    void logout_SUCCESS_CookieIsRemoved() {
        given()
            .redirects().follow(false)
            .when().get(BASE_PATH + "/logout")
            .then()
            .statusCode(Status.FOUND.getStatusCode())
            .header("location", Matchers.equalTo("http://localhost:8081/"))
            .cookie("remsfal_access_token", RestAssuredMatchers.detailedCookie()
                    .path("/")
                    .sameSite("Strict")
                    .httpOnly(true)
                    .secured(true)
                    .maxAge(0))
            .cookie("remsfal_refresh_token", RestAssuredMatchers.detailedCookie()
                    .path("/api")
                    .sameSite("Strict")
                    .httpOnly(true)
                    .secured(true)
                    .maxAge(0));
    }

    @Test
    void jwks_SUCCESS_returnsKeySet() {
        given()
            .when().get(BASE_PATH + "/jwks")
            .then()
            .statusCode(Status.OK.getStatusCode())
            .body("keys[0].kty", Matchers.equalTo("RSA"))
            .body("keys[0].kid", Matchers.equalTo("remsfal-platform-key"))
            .body("keys[0].alg", Matchers.equalTo("RS256"));
    }

    @Test
    void jwks_SUCCESS_publishesDerivedPublicKey() throws Exception {
        final RSAPublicKey expected = (RSAPublicKey) KeyLoader.loadPublicKey("test-keys/publicKey.pem");
        final String modulus = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(toUnsignedBytes(expected.getModulus()));

        given()
            .when().get(BASE_PATH + "/jwks")
            .then()
            .statusCode(Status.OK.getStatusCode())
            .body("keys", Matchers.hasSize(1))
            .body("keys[0].n", Matchers.equalTo(modulus))
            .body("keys[0].use", Matchers.equalTo("sig"))
            .body("keys[0]", Matchers.not(Matchers.hasKey("d")));
    }

    private static byte[] toUnsignedBytes(final BigInteger value) {
        final byte[] bytes = value.toByteArray();
        return bytes[0] == 0 ? Arrays.copyOfRange(bytes, 1, bytes.length) : bytes;
    }

    @Test
    void refresh_SUCCESS_tokensAreRefreshed() {
        // Don't use setupTestUsers() here as it inserts a random refresh token
        // Instead, build the refresh token cookie which will create the proper token in the database
        insertAddress(TestData.ADDRESS_ID_1, TestData.ADDRESS_STREET_1,
            TestData.ADDRESS_CITY_1, TestData.ADDRESS_PROVINCE_1,
            TestData.ADDRESS_ZIP_1, TestData.ADDRESS_COUNTRY_1);
        insertUser(TestData.USER_ID_1, TestData.USER_TOKEN_1,
            TestData.USER_EMAIL_1, TestData.USER_FIRST_NAME_1,
            TestData.USER_LAST_NAME_1, TestData.ADDRESS_ID_1);

        final var refreshCookie = buildRefreshTokenCookie(
            TestData.USER_ID_1,
            TestData.USER_EMAIL_1,
            null);

        given()
            .cookie(refreshCookie)
            .when().post(BASE_PATH + "/refresh")
            .then()
            .statusCode(Status.NO_CONTENT.getStatusCode())
            .cookie("remsfal_access_token", RestAssuredMatchers.detailedCookie()
                    .path("/")
                    .sameSite("Strict")
                    .httpOnly(true)
                    .secured(true))
            .cookie("remsfal_refresh_token", RestAssuredMatchers.detailedCookie()
                    .path("/api")
                    .sameSite("Strict")
                    .httpOnly(true)
                    .secured(true));
    }

    @Test
    void refresh_FAILED_noRefreshToken() {
        given()
            .when().post(BASE_PATH + "/refresh")
            .then()
            .statusCode(Status.UNAUTHORIZED.getStatusCode());
    }

    @Test
    void verifyAdditionalEmail_SUCCESS_marksAdditionalEmailAsVerified() {
        final UUID additionalEmailId = UUID.randomUUID();
        final String verificationToken = UUID.randomUUID().toString();

        insertAddress(TestData.ADDRESS_ID_1, TestData.ADDRESS_STREET_1,
            TestData.ADDRESS_CITY_1, TestData.ADDRESS_PROVINCE_1,
            TestData.ADDRESS_ZIP_1, TestData.ADDRESS_COUNTRY_1);
        insertUser(TestData.USER_ID_1, TestData.USER_TOKEN_1,
            TestData.USER_EMAIL_1, TestData.USER_FIRST_NAME_1,
            TestData.USER_LAST_NAME_1, TestData.ADDRESS_ID_1);

        runInTransaction(() -> entityManager.createNativeQuery(
            "INSERT INTO user_additional_email (id, user_id, email, verified, verification_token, verification_token_expires_at) "
                + "VALUES (?,?,?,?,?,?)")
            .setParameter(1, additionalEmailId)
            .setParameter(2, TestData.USER_ID_1)
            .setParameter(3, TestData.ALTERNATIVE_EMAIL_1)
            .setParameter(4, false)
            .setParameter(5, verificationToken)
            .setParameter(6, LocalDateTime.now().plusHours(1))
            .executeUpdate());

        given()
            .queryParam("token", verificationToken)
            .when().get(BASE_PATH + "/verify-additional-email")
            .then()
            .statusCode(Status.NO_CONTENT.getStatusCode());

        final Boolean verified = runInTransaction(() -> entityManager.createQuery(
            "SELECT ae.verified FROM AdditionalEmailEntity ae WHERE ae.id = :id",
            Boolean.class)
            .setParameter("id", additionalEmailId)
            .getSingleResult());
        assertEquals(Boolean.TRUE, verified);
    }

    @Test
    void verifyAdditionalEmail_FAIL_tokenExpired() {
        final UUID additionalEmailId = UUID.randomUUID();
        final String verificationToken = UUID.randomUUID().toString();

        insertAddress(TestData.ADDRESS_ID_1, TestData.ADDRESS_STREET_1,
            TestData.ADDRESS_CITY_1, TestData.ADDRESS_PROVINCE_1,
            TestData.ADDRESS_ZIP_1, TestData.ADDRESS_COUNTRY_1);
        insertUser(TestData.USER_ID_1, TestData.USER_TOKEN_1,
            TestData.USER_EMAIL_1, TestData.USER_FIRST_NAME_1,
            TestData.USER_LAST_NAME_1, TestData.ADDRESS_ID_1);

        runInTransaction(() -> entityManager.createNativeQuery(
            "INSERT INTO user_additional_email (id, user_id, email, verified, verification_token, verification_token_expires_at) "
                + "VALUES (?,?,?,?,?,?)")
            .setParameter(1, additionalEmailId)
            .setParameter(2, TestData.USER_ID_1)
            .setParameter(3, TestData.ALTERNATIVE_EMAIL_1)
            .setParameter(4, false)
            .setParameter(5, verificationToken)
            .setParameter(6, LocalDateTime.now().minusHours(1))
            .executeUpdate());

        given()
            .queryParam("token", verificationToken)
            .when().get(BASE_PATH + "/verify-additional-email")
            .then()
            .statusCode(Status.BAD_REQUEST.getStatusCode());
    }

}
