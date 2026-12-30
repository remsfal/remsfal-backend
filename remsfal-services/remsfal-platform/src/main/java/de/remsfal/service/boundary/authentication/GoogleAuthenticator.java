package de.remsfal.service.boundary.authentication;

import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeTokenRequest;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken.Payload;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.googleapis.auth.oauth2.GoogleOAuthConstants;
import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.JsonFactory;
import com.google.api.client.json.gson.GsonFactory;

import de.remsfal.common.authentication.UnauthorizedException;
import de.remsfal.service.entity.dto.UserIdentityEntity.IdentityProvider;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.ForbiddenException;
import jakarta.ws.rs.core.UriBuilder;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.GeneralSecurityException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.eclipse.microprofile.config.inject.ConfigProperty;

@ApplicationScoped
public class GoogleAuthenticator implements OidcAuthenticator {

    private static final String NOT_SET = "not-set";

    @ConfigProperty(name = "de.remsfal.auth.oidc.auth-server-url",
        defaultValue = GoogleOAuthConstants.AUTHORIZATION_SERVER_URL)
    private String authServerURL;

    @ConfigProperty(name = "de.remsfal.auth.oidc.response-type", defaultValue = "code")
    private String authResponseType;

    @ConfigProperty(name = "de.remsfal.auth.oidc.scopes", defaultValue = "openid email")
    private String authScopes;

    @ConfigProperty(name = "de.remsfal.auth.oidc.client-id")
    private String authClientId;

    @ConfigProperty(name = "de.remsfal.auth.oidc.client-secret")
    private String authClientSecret;

    /**
     * Additional OAuth client IDs whose ID tokens are accepted besides {@code client-id} (e.g. a separate iOS
     * client). Native apps request the ID token for the web client ID ({@code serverClientId}), so usually no
     * additional entry is required.
     */
    @ConfigProperty(name = "de.remsfal.auth.oidc.additional-audiences")
    Optional<List<String>> additionalAudiences;

    /**
     * For maximum efficiency, a single globally-shared instance of the HTTP transport.
     */
    private final HttpTransport transport = new NetHttpTransport.Builder().build();

    /**
     * For maximum efficiency, a single globally-shared instance of the JSON factory.
     */
    private final JsonFactory jsonFactory = GsonFactory.getDefaultInstance();

    /**
     * For maximum efficiency, a single globally-shared instance of the GoogleIdTokenVerifier.
     * It checks the signature (Google public keys), the issuer and the expiry of an ID token.
     * The audience is checked separately in {@link #validateClaims(GoogleIdToken, Collection)}.
     */
    private final GoogleIdTokenVerifier tokenVerifier = new GoogleIdTokenVerifier
        .Builder(transport, jsonFactory)
        .build();

    @Override
    public IdentityProvider provider() {
        return IdentityProvider.GOOGLE;
    }

    @Override
    public URI getAuthorizationCodeURI(final String redirectUri, final String state) {
        return UriBuilder.fromUri(authServerURL)
            .queryParam("response_type", authResponseType)
            .queryParam("client_id", authClientId)
            .queryParam("redirect_uri", redirectUri)
            .queryParam("scope", authScopes)
            .queryParam("state", state)
            .build();
    }

    @Override
    public ExternalIdentity authenticate(final String code, final URI redirectUri) {
        final GoogleIdToken idToken = getIdToken(code, redirectUri);
        if (idToken == null || idToken.getPayload() == null) {
            throw new ForbiddenException("Invalid ID token");
        }
        final Payload payload = idToken.getPayload();
        if (payload.getSubject() == null || payload.getEmail() == null) {
            throw new ForbiddenException("ID token does not contain subject and email");
        }
        validateClaims(idToken, getAllowedAudiences());
        return toIdentity(payload);
    }

    /**
     * Verifies a Google ID token that a native app obtained directly from the operating system (Android:
     * Credential Manager, iOS: Google Sign-In SDK) and posted to {@code POST /api/v1/authentication/token}.
     * <p>
     * Like the native Apple login, the app generates a random nonce per sign-in, passes its SHA-256 hash
     * ({@link OAuthStateManager#hash(String)}) to Google and sends the raw nonce to the backend. The ID token
     * must carry exactly this hash in its {@code nonce} claim. An ID token alone (e.g. leaked through a debug
     * log) is therefore not sufficient to sign in.
     *
     * @param idToken the raw ID token (JWT) as sent by the app
     * @param nonce   the raw nonce; the token must carry its SHA-256 hash
     * @return the verified identity
     * @throws UnauthorizedException if the token or nonce is missing, the token is malformed, invalid, issued for
     *                               another client or bound to another nonce
     */
    public ExternalIdentity authenticateNative(final String idToken, final String nonce) {
        if (idToken == null || idToken.isBlank()) {
            throw new UnauthorizedException("Missing ID token");
        }
        if (nonce == null || nonce.isBlank()) {
            throw new UnauthorizedException("Missing nonce");
        }
        final GoogleIdToken verified;
        try {
            verified = verifyNativeIdToken(idToken);
        } catch (IllegalArgumentException | IOException e) {
            throw new UnauthorizedException("Malformed ID token", e);
        } catch (GeneralSecurityException e) {
            throw new UnauthorizedException("Unable to verify signature", e);
        }
        if (verified == null) {
            throw new UnauthorizedException("Invalid ID token");
        }
        validateClaims(verified, getAllowedAudiences());
        validateNonce(verified, nonce);
        return toIdentity(verified.getPayload());
    }

    /**
     * Verifies the signature (Google public keys), the issuer and the expiry of a natively obtained ID token.
     * Package-private so that tests can verify the remaining checks without a token signed by Google.
     *
     * @param idToken the raw ID token (JWT)
     * @return the parsed ID token, or {@code null} if it is invalid
     */
    GoogleIdToken verifyNativeIdToken(final String idToken) throws GeneralSecurityException, IOException {
        return tokenVerifier.verify(idToken);
    }

    /**
     * Checks that the {@code nonce} claim of an already signature-verified ID token is the SHA-256 hash of the
     * raw nonce the app sent along with the token (same scheme as the native Apple login).
     *
     * @throws UnauthorizedException if the claim is missing or does not match
     */
    static void validateNonce(final GoogleIdToken idToken, final String nonce) {
        final String claim = idToken.getPayload() != null ? idToken.getPayload().getNonce() : null;
        final String expected = OAuthStateManager.hash(nonce);
        if (claim == null || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
            claim.getBytes(StandardCharsets.UTF_8))) {
            throw new UnauthorizedException("ID token nonce does not match");
        }
    }

    private static ExternalIdentity toIdentity(final Payload payload) {
        return new ExternalIdentity(IdentityProvider.GOOGLE, payload.getSubject(),
            payload.getEmail().trim().toLowerCase(), Boolean.TRUE.equals(payload.getEmailVerified()));
    }

    /**
     * Returns all OAuth client IDs (audiences) for which ID tokens are accepted.
     */
    Set<String> getAllowedAudiences() {
        final Set<String> audiences = new LinkedHashSet<>();
        addAudience(audiences, authClientId);
        additionalAudiences.ifPresent(list -> list.forEach(audience -> addAudience(audiences, audience)));
        return audiences;
    }

    private static void addAudience(final Set<String> audiences, final String audience) {
        if (audience != null && !audience.isBlank() && !NOT_SET.equals(audience)) {
            audiences.add(audience.trim());
        }
    }

    /**
     * Checks the claims of an already signature-verified ID token.
     * <ul>
     * <li>{@code aud}: the token must have been issued for allowed client IDs only; an additional unknown
     * audience is rejected as well (OpenID Connect Core 1.0, section 3.1.3.7, no. 3). Without this check a
     * valid Google ID token of any other app would be accepted and, since identities are linked by verified
     * email, could even sign in to an existing account (token substitution).</li>
     * <li>{@code sub} and {@code email}: required to identify the user.</li>
     * </ul>
     *
     * @throws UnauthorizedException if a check fails
     */
    static void validateClaims(final GoogleIdToken idToken, final Collection<String> allowedAudiences) {
        final Payload payload = idToken.getPayload();
        if (payload == null) {
            throw new UnauthorizedException("ID token has no payload");
        }
        final List<String> tokenAudiences = payload.getAudienceAsList();
        final boolean audienceAllowed = tokenAudiences != null
            && !tokenAudiences.isEmpty()
            && allowedAudiences.containsAll(tokenAudiences);
        if (!audienceAllowed) {
            throw new UnauthorizedException("ID token was issued for a different client");
        }
        if (payload.getSubject() == null || payload.getSubject().isBlank()) {
            throw new UnauthorizedException("ID token contains no subject");
        }
        if (payload.getEmail() == null || payload.getEmail().isBlank()) {
            throw new UnauthorizedException("ID token contains no email");
        }
    }

    GoogleIdToken getIdToken(final String code, final URI redirectUri) {
        try {
            final GoogleTokenResponse response = new GoogleAuthorizationCodeTokenRequest(transport, jsonFactory,
                authClientId, authClientSecret, code, redirectUri.toASCIIString())
                .execute();
            return verifyIdToken(response.getIdToken());
        } catch (IOException e) {
            throw new ForbiddenException("Unable to extract ID token", e);
        }
    }

    private GoogleIdToken verifyIdToken(final String idToken) throws IOException {
        try {
            if (idToken == null) {
                throw new ForbiddenException("Unable to retrieve ID token");
            }
            return tokenVerifier.verify(idToken);
        } catch (GeneralSecurityException e) {
            throw new UnauthorizedException("Unable to verify signature", e);
        }
    }

}
