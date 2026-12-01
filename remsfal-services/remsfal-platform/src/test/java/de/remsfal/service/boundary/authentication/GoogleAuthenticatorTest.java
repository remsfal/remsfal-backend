package de.remsfal.service.boundary.authentication;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.json.webtoken.JsonWebSignature;

import de.remsfal.common.authentication.UnauthorizedException;

/**
 * Unit tests for the native login and the claim checks of {@link GoogleAuthenticator}, in particular the
 * audience check that ensures only ID tokens issued for REMSFAL's own OAuth client are accepted.
 */
class GoogleAuthenticatorTest {

    private static final String OWN_CLIENT_ID = "own-client.apps.googleusercontent.com";
    private static final String OTHER_CLIENT_ID = "other-app.apps.googleusercontent.com";
    private static final Set<String> ALLOWED = Set.of(OWN_CLIENT_ID);

    private static GoogleIdToken token(final Object audience, final String subject, final String email) {
        final GoogleIdToken.Payload payload = new GoogleIdToken.Payload()
            .setSubject(subject)
            .setAudience(audience)
            .setEmail(email)
            .setEmailVerified(true);
        return new GoogleIdToken(new JsonWebSignature.Header(), payload, new byte[1], new byte[1]);
    }

    @Test
    void validateClaims_SUCCESS_ownAudience() {
        final GoogleIdToken idToken = token(OWN_CLIENT_ID, "google-subject", "user@example.org");
        assertDoesNotThrow(() -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
    }

    @Test
    void validateClaims_SUCCESS_audienceList() {
        final GoogleIdToken idToken = token(List.of(OTHER_CLIENT_ID, OWN_CLIENT_ID), "google-subject",
            "user@example.org");
        assertDoesNotThrow(() -> GoogleAuthenticator.validateClaims(idToken, ALLOWED));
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
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative(null));
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative(" "));
    }

    @Test
    void authenticateNative_FAILED_malformedToken() {
        final GoogleAuthenticator authenticator = new GoogleAuthenticator();
        assertThrows(UnauthorizedException.class, () -> authenticator.authenticateNative("not-a-jwt"));
    }

}
