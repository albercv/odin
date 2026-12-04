package com.e2d.odin.application.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class RefreshAccessTokenTest {

    private final OAuthFixture f = new OAuthFixture();

    private static void expectInvalidGrant(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(OAuthError.class).extracting("error").isEqualTo("invalid_grant");
    }

    private TokenPair refresh(String token) {
        return f.refresh.execute(token, OAuthFixture.CLIENT, Optional.of(OAuthFixture.RESOURCE));
    }

    @Test
    void rotatesRefreshAndIssuesNewAccess() {
        TokenPair first = f.tokensFor(f.givenWorker());
        TokenPair second = refresh(first.refreshToken());
        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken()).startsWith("odin-rt_");
        assertThat(second.accessToken()).isNotEqualTo(first.accessToken());
        assertThat(f.introspect.execute(second.accessToken())).isEqualTo(f.introspect.execute(first.accessToken()));
    }

    @Test
    void reusingRotatedRefreshIsInvalidGrantAndRevokesGrant() {
        TokenPair first = f.tokensFor(f.givenWorker());
        TokenPair second = refresh(first.refreshToken());
        expectInvalidGrant(() -> refresh(first.refreshToken()));
        assertThat(f.introspect.execute(second.accessToken())).isEmpty();
        expectInvalidGrant(() -> refresh(second.refreshToken()));
    }

    @Test
    void expiredRefreshIsInvalidGrant() {
        TokenPair first = f.tokensFor(f.givenWorker());
        f.clock.advance(Duration.ofDays(30).plusSeconds(1));
        expectInvalidGrant(() -> refresh(first.refreshToken()));
    }

    @Test
    void refreshOfOtherClientIsInvalidGrant() {
        TokenPair first = f.tokensFor(f.givenWorker());
        expectInvalidGrant(() -> f.refresh.execute(first.refreshToken(), "odin-client-otro", Optional.empty()));
    }

    @Test
    void otherResourceIsInvalidTarget() {
        TokenPair first = f.tokensFor(f.givenWorker());
        assertThatThrownBy(() -> f.refresh.execute(first.refreshToken(), OAuthFixture.CLIENT,
                Optional.of("https://otro.test/mcp"))).isInstanceOf(OAuthError.class)
                .extracting("error").isEqualTo("invalid_target");
    }

    @Test
    void revokedKeyMakesRefreshInvalidGrant() {
        OAuthFixture.Worker worker = f.givenWorker();
        TokenPair first = f.tokensFor(worker);
        f.revokeKey(worker);
        expectInvalidGrant(() -> refresh(first.refreshToken()));
    }

    @Test
    void accessTokenIsNotARefreshToken() {
        TokenPair first = f.tokensFor(f.givenWorker());
        expectInvalidGrant(() -> refresh(first.accessToken()));
        expectInvalidGrant(() -> refresh(null));
    }
}
