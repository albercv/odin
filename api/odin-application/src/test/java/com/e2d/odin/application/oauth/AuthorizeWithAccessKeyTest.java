package com.e2d.odin.application.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.e2d.odin.domain.audit.AuditAction;
import com.e2d.odin.domain.oauth.AuthorizationCode;
import com.e2d.odin.domain.shared.UnauthorizedException;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AuthorizeWithAccessKeyTest {

    private final OAuthFixture f = new OAuthFixture();

    private AuthorizationRequest request(String responseType, String clientId, String redirect, String challenge,
            String method, Optional<String> resource) {
        return new AuthorizationRequest(responseType, clientId, redirect, challenge, method, resource);
    }

    private void expectError(AuthorizationRequest request, String error) {
        assertThatThrownBy(() -> f.authorize.checkRequest(request)).isInstanceOf(OAuthError.class)
                .extracting("error").isEqualTo(error);
    }

    @Test
    void issuesSingleUseCodeBoundToClientRedirectChallengeAndResource() {
        OAuthFixture.Worker worker = f.givenWorker();
        String code = f.codeFor(worker);
        assertThat(code).startsWith("odin-code_");
        AuthorizationCode stored = f.oauth.findCode(f.secrets.hash(code)).orElseThrow();
        assertThat(stored.accessKeyId()).isEqualTo(worker.keyId());
        assertThat(stored.clientId()).isEqualTo(OAuthFixture.CLIENT);
        assertThat(stored.redirectUri()).isEqualTo(OAuthFixture.CALLBACK);
        assertThat(stored.codeChallenge()).isEqualTo(OAuthFixture.CHALLENGE);
        assertThat(stored.resource()).isEqualTo(OAuthFixture.RESOURCE);
        assertThat(stored.usedAt()).isEmpty();
    }

    @Test
    void redirectNotAllowedIsPageError() {
        AuthorizationRequest r = request("code", OAuthFixture.CLIENT, "https://evil.test/cb", OAuthFixture.CHALLENGE,
                "S256", Optional.empty());
        assertThatThrownBy(() -> f.authorize.checkRedirect(r)).isInstanceOf(OAuthError.class)
                .extracting("error").isEqualTo("invalid_request");
    }

    @Test
    void missingClientIdIsPageError() {
        AuthorizationRequest r = request("code", " ", OAuthFixture.CALLBACK, OAuthFixture.CHALLENGE, "S256",
                Optional.empty());
        assertThatThrownBy(() -> f.authorize.checkRedirect(r)).isInstanceOf(OAuthError.class);
    }

    @Test
    void plainChallengeMethodIsInvalidRequest() {
        expectError(request("code", OAuthFixture.CLIENT, OAuthFixture.CALLBACK, OAuthFixture.CHALLENGE, "plain",
                Optional.empty()), "invalid_request");
    }

    @Test
    void missingChallengeIsInvalidRequest() {
        expectError(request("code", OAuthFixture.CLIENT, OAuthFixture.CALLBACK, null, "S256", Optional.empty()),
                "invalid_request");
    }

    @Test
    void tokenResponseTypeIsUnsupported() {
        expectError(request("token", OAuthFixture.CLIENT, OAuthFixture.CALLBACK, OAuthFixture.CHALLENGE, "S256",
                Optional.empty()), "unsupported_response_type");
    }

    @Test
    void otherResourceIsInvalidTarget() {
        expectError(request("code", OAuthFixture.CLIENT, OAuthFixture.CALLBACK, OAuthFixture.CHALLENGE, "S256",
                Optional.of("https://otro.test/mcp")), "invalid_target");
    }

    @Test
    void absentResourceDefaultsToServerResource() {
        OAuthFixture.Worker worker = f.givenWorker();
        String code = f.authorize.execute(request("code", OAuthFixture.CLIENT, OAuthFixture.CALLBACK,
                OAuthFixture.CHALLENGE, "S256", Optional.empty()), worker.plainKey());
        assertThat(f.oauth.findCode(f.secrets.hash(code)).orElseThrow().resource()).isEqualTo(OAuthFixture.RESOURCE);
    }

    @Test
    void revokedKeyIsUnauthorized() {
        OAuthFixture.Worker worker = f.givenWorker();
        f.revokeKey(worker);
        assertThatThrownBy(() -> f.codeFor(worker)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> f.authorize.execute(f.request(), "odin_nope_nope"))
                .isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void inactiveMembershipIsUnauthorized() {
        OAuthFixture.Worker worker = f.givenWorker();
        f.deactivateMembership(worker);
        assertThatThrownBy(() -> f.codeFor(worker)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void recordsOauthConnectedWithKeyPrefix() {
        OAuthFixture.Worker worker = f.givenWorker();
        f.codeFor(worker);
        assertThat(f.audit.entries).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo(AuditAction.OAUTH_CONNECTED);
            assertThat(e.details()).containsEntry("prefix", worker.prefix()).containsEntry("redirectHost", "claude.ai");
        });
    }

    @Test
    void codeExpiresAfterFiveMinutes() {
        String code = f.codeFor(f.givenWorker());
        assertThat(f.oauth.findCode(f.secrets.hash(code)).orElseThrow().expiresAt())
                .isEqualTo(f.clock.instant().plus(Duration.ofMinutes(5)));
    }
}
