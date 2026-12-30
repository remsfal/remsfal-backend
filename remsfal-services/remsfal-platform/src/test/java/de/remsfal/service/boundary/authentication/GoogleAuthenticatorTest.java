package de.remsfal.service.boundary.authentication;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.json.webtoken.JsonWebSignature;

import de.remsfal.common.authentication.UnauthorizedException;

/**
 * Unit tests for the native login and the claim checks of {@link GoogleAuthenticator}, in particular the
 * audience check that ensures only ID tokens issued for REMSFAL's own OAuth client are accepted, and the nonce
 * check that binds an ID token to the sign-in of the app.
 */
class GoogleAuthenticatorTest {

    private static final String OWN_CLIENT_ID = "own-client.apps.googleusercontent.com";
    private static final String OTHER_CLIENT_ID = "other-app.apps.googleusercontent.com";
    private static final Set<String> ALLOWED = Set.of(OWN_CLIENT_ID);
    private static final String NONCE = "raw-nonce-generated-by-the-app";

    private static GoogleIdToken token(final Object audience, final String subject, final String email) {
        final GoogleIdToken.Payload payload = new GoogleIdToken.Payload()
            .setSubject(subject)
            .setAudience(audience)
            .setEmail(email)
            .setEmailVerified(true);
        return new GoogleIdToken(new JsonWebSignature.Header(), payload, new byte[1], new byte[1]);
    }

    private static GoogleIdToken tokenWithNonce(final String nonceClaim) {
        final GoogleIdToken idToken = token(OWN_CLIENT_ID, "google-subject", "user@example.org");
        idToken.getPayload().setNonce(nonceClaim);
        return idToken;
    }

    @Test
    void validateClaims_SUCCESS_ownAudience() {
        final GoogleIdToken idToken = token(OWN_CLIENT_ID, "google-subject", "user@example.org");
        assertDoesNotThrow(() -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
    }

    @Test
    void validateClaims_SUCCESS_allAudiencesAllowed() {
        final GoogleIdToken idToken = token(List.of(OTHER_CLIENT_ID, OWN_CLIENT_ID), "google-subject",
            "user@example.org");
        assertDoesNotThrow(() -> GoogleAuthenticator.validateClaims(idToken,
            Set.of(OWN_CLIENT_ID, OTHER_CLIENT_ID)));
    }

    @Test
    void validateClaims_FAILED_additionalUnknownAudience() {
        final GoogleIdToken idToken = token(List.of(OTHER_CLIENT_ID, OWN_CLIENT_ID), "google-subject",
            "user@example.org");
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
    }

    @Test
    void validateClaims_FAILED_tokenOfAnotherApp() {
        final GoogleIdToken idToken = token(OTHER_CLIENT_ID, "google-subject", "user@example.org");
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
    }

    @Test
    void validateClaims_FAILED_noAudience() {
        final GoogleIdToken idToken = token(null, "google-subject", "user@example.org");
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
    }

    @Test
    void validateClaims_FAILED_noAllowedAudienceConfigured() {
        final GoogleIdToken idToken = token(OWN_CLIENT_ID, "google-subject", "user@example.org");
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(idToken, Set.of()));
    }

    @Test
    void validateClaims_FAILED_noSubject() {
        final GoogleIdToken idToken = token(OWN_CLIENT_ID, null, "user@example.org");
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
    }

    @Test
    void validateClaims_FAILED_noEmail() {
        final GoogleIdToken idToken = token(OWN_CLIENT_ID, "google-subject", null);
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
    }

    @Test
    void getAllowedAudiences_SUCCESS_ignoresUnsetAndBlankEntries() {
        final GoogleAuthenticator authenticator = new GoogleAuthenticator();
        authenticator.additionalAudiences = Optional.of(List.of(" ios-client ", "not-set", " "));
        assertEquals(Set.of("ios-client"), authenticator.getAllowedAudiences());
    }

    @Test
    void authenticateNative_FAILED_missingToken() {
        final GoogleAuthenticator authenticator = new GoogleAuthenticator();
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative(null, NONCE));
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative(" ", NONCE));
    }

    @Test
    void authenticateNative_FAILED_missingNonce() {
        final GoogleAuthenticator authenticator = new GoogleAuthenticator();
        final UnauthorizedException e = assertThrows(UnauthorizedException.class,
            () -> authenticator.authenticateNative("any-token", null));
        assertEquals("Missing nonce", e.getMessage());
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative("any-token", " "));
    }

    @Test
    void authenticateNative_FAILED_malformedToken() {
        final GoogleAuthenticator authenticator = new GoogleAuthenticator();
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative("not-a-jwt", NONCE));
    }

    @Test
    void validateNonce_SUCCESS_tokenCarriesHashOfRawNonce() {
        final GoogleIdToken idToken = tokenWithNonce(OAuthStateManager.hash(NONCE));
        assertDoesNotThrow(() -> GoogleAuthenticator.validateNonce(idToken, NONCE));
    }

    @Test
    void validateNonce_FAILED_otherNonce() {
        final GoogleIdToken idToken = tokenWithNonce(OAuthStateManager.hash("another-nonce"));
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateNonce(idToken, NONCE));
    }

    @Test
    void validateNonce_FAILED_rawNonceInsteadOfHash() {
        final GoogleIdToken idToken = tokenWithNonce(NONCE);
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateNonce(idToken, NONCE));
    }

    @Test
    void validateNonce_FAILED_tokenWithoutNonce() {
        final GoogleIdToken idToken = token(OWN_CLIENT_ID, "google-subject", "user@example.org");
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateNonce(idToken, NONCE));
    }

    private static GoogleAuthenticator authenticatorForOwnClient() {
        final GoogleAuthenticator authenticator = spy(new GoogleAuthenticator());
        authenticator.additionalAudiences = Optional.of(List.of(OWN_CLIENT_ID));
        return authenticator;
    }

    @Test
    void authenticateNative_SUCCESS_validTokenAndNonce() throws Exception {
        final GoogleAuthenticator authenticator = authenticatorForOwnClient();
        doReturn(tokenWithNonce(OAuthStateManager.hash(NONCE))).when(authenticator).verifyNativeIdToken("id-token");
        final ExternalIdentity identity = authenticator.authenticateNative("id-token", NONCE);
        assertEquals("google-subject", identity.subject());
        assertEquals("user@example.org", identity.email());
    }

    @Test
    void authenticateNative_FAILED_wrongNonce() throws Exception {
        final GoogleAuthenticator authenticator = authenticatorForOwnClient();
        doReturn(tokenWithNonce(OAuthStateManager.hash(NONCE))).when(authenticator).verifyNativeIdToken("id-token");
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative("id-token", "guessed"));
    }

    @Test
    void authenticateNative_FAILED_invalidToken() throws Exception {
        final GoogleAuthenticator authenticator = authenticatorForOwnClient();
        doReturn(null).when(authenticator).verifyNativeIdToken("id-token");
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative("id-token", NONCE));
    }

    @Test
    void authenticateNative_FAILED_invalidSignature() throws Exception {
        final GoogleAuthenticator authenticator = authenticatorForOwnClient();
        doThrow(new GeneralSecurityException("bad signature")).when(authenticator).verifyNativeIdToken("id-token");
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative("id-token", NONCE));
    }

    @Test
    void authenticate_SUCCESS_webTokenOfOwnClient() {
        final GoogleAuthenticator authenticator = authenticatorForOwnClient();
        doReturn(token(OWN_CLIENT_ID, "google-subject", "User@Example.org"))
            .when(authenticator).getIdToken(any(), any());
        final ExternalIdentity identity = authenticator.authenticate("code", URI.create("http://localhost/cb"));
        assertEquals("user@example.org", identity.email());
    }

    @Test
    void authenticate_FAILED_webTokenOfAnotherApp() {
        final GoogleAuthenticator authenticator = authenticatorForOwnClient();
        doReturn(token(OTHER_CLIENT_ID, "google-subject", "user@example.org"))
            .when(authenticator).getIdToken(any(), any());
        final URI redirectUri = URI.create("http://localhost/cb");
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticate("code", redirectUri));
    }

    @Test
    void validateClaims_FAILED_noPayload() {
        final GoogleIdToken idToken = mock(GoogleIdToken.class);
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
    }

    @Test
    void validateClaims_FAILED_noAudienceList() {
        final GoogleIdToken idToken = mock(GoogleIdToken.class);
        final GoogleIdToken.Payload payload = mock(GoogleIdToken.Payload.class);
        when(payload.getAudienceAsList()).thenReturn(null);
        when(idToken.getPayload()).thenReturn(payload);
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
    }

    @Test
    void validateClaims_FAILED_blankSubjectOrEmail() {
        final GoogleIdToken blankSubject = token(OWN_CLIENT_ID, " ", "user@example.org");
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(blankSubject, ALLOWED));
        final GoogleIdToken blankEmail = token(OWN_CLIENT_ID, "google-subject", " ");
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateClaims(blankEmail, ALLOWED));
    }

    @Test
    void validateNonce_FAILED_noPayload() {
        final GoogleIdToken idToken = mock(GoogleIdToken.class);
        assertThrows(UnauthorizedException.class, () -> GoogleAuthenticator.validateNonce(idToken, NONCE));
    }

}
