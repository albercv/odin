package com.e2d.odin.application.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class ExchangeAuthorizationCodeTest {

    private final OAuthFixture f = new OAuthFixture();

    private static void expectError(ThrowingCallable call, String error) {
        assertThatThrownBy(call).isInstanceOf(OAuthError.class).extracting("error").isEqualTo(error);
    }

    private TokenPair exchange(String code, String client, String redirect, String verifier, Optional<String> resource) {
        return f.exchange.execute(code, client, redirect, verifier, resource);
    }

    @Test
    void exchangesCodeForAccessAndRefresh() {
        TokenPair pair = f.tokensFor(f.givenWorker());
        assertThat(pair.accessToken()).startsWith("odin-at_");
        assertThat(pair.refreshToken()).startsWith("odin-rt_");
        assertThat(pair.expiresInSeconds()).isEqualTo(3600);
        assertThat(f.introspect.execute(pair.accessToken())).isPresent();
    }

    @Test
    void codeIsSingleUseAndSecondExchangeRevokesGrant() {
        String code = f.codeFor(f.givenWorker());
        TokenPair first = exchange(code, OAuthFixture.CLIENT, OAuthFixture.CALLBACK, OAuthFixture.VERIFIER,
                Optional.empty());
        expectError(() -> exchange(code, OAuthFixture.CLIENT, OAuthFixture.CALLBACK, OAuthFixture.VERIFIER,
                Optional.empty()), "invalid_grant");
        assertThat(f.introspect.execute(first.accessToken())).isEmpty();
    }

    @Test
    void wrongVerifierIsInvalidGrant() {
        String code = f.codeFor(f.givenWorker());
        expectError(() -> exchange(code, OAuthFixture.CLIENT, OAuthFixture.CALLBACK,
                OAuthFixture.VERIFIER.replace('d', 'e'), Optional.empty()), "invalid_grant");
    }

    @Test
    void wrongClientIdIsInvalidGrant() {
        String code = f.codeFor(f.givenWorker());
        expectError(() -> exchange(code, "odin-client-otro", OAuthFixture.CALLBACK, OAuthFixture.VERIFIER,
                Optional.empty()), "invalid_grant");
    }

    @Test
    void wrongRedirectIsInvalidGrant() {
        String code = f.codeFor(f.givenWorker());
        expectError(() -> exchange(code, OAuthFixture.CLIENT, "https://claude.ai/otra", OAuthFixture.VERIFIER,
                Optional.empty()), "invalid_grant");
    }

    @Test
    void expiredCodeIsInvalidGrant() {
        String code = f.codeFor(f.givenWorker());
        f.clock.advance(Duration.ofMinutes(5).plusSeconds(1));
        expectError(() -> exchange(code, OAuthFixture.CLIENT, OAuthFixture.CALLBACK, OAuthFixture.VERIFIER,
                Optional.empty()), "invalid_grant");
    }

    @Test
    void unknownCodeIsInvalidGrant() {
        expectError(() -> exchange("odin-code_nope", OAuthFixture.CLIENT, OAuthFixture.CALLBACK,
                OAuthFixture.VERIFIER, Optional.empty()), "invalid_grant");
        expectError(() -> exchange(null, OAuthFixture.CLIENT, OAuthFixture.CALLBACK, OAuthFixture.VERIFIER,
                Optional.empty()), "invalid_grant");
    }

    @Test
    void otherResourceIsInvalidTarget() {
        String code = f.codeFor(f.givenWorker());
        expectError(() -> exchange(code, OAuthFixture.CLIENT, OAuthFixture.CALLBACK, OAuthFixture.VERIFIER,
                Optional.of("https://otro.test/mcp")), "invalid_target");
    }

    @Test
    void revokedKeyBeforeExchangeIsInvalidGrant() {
        OAuthFixture.Worker worker = f.givenWorker();
        String code = f.codeFor(worker);
        f.revokeKey(worker);
        expectError(() -> exchange(code, OAuthFixture.CLIENT, OAuthFixture.CALLBACK, OAuthFixture.VERIFIER,
                Optional.empty()), "invalid_grant");
    }
}
