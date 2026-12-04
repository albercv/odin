package com.e2d.odin.domain.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PkceTest {

    private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

    @Test
    void matchesRfc7636Example() {
        assertThat(Pkce.matches(VERIFIER, CHALLENGE)).isTrue();
    }

    @Test
    void rejectsWrongVerifier() {
        assertThat(Pkce.matches(VERIFIER.replace('d', 'e'), CHALLENGE)).isFalse();
        assertThat(Pkce.matches(null, CHALLENGE)).isFalse();
        assertThat(Pkce.matches(VERIFIER, null)).isFalse();
    }

    @Test
    void rejectsVerifierShorterThan43OrWithInvalidCharacters() {
        assertThat(Pkce.matches("a".repeat(42), CHALLENGE)).isFalse();
        assertThat(Pkce.matches("a".repeat(129), CHALLENGE)).isFalse();
        assertThat(Pkce.matches(VERIFIER.substring(1) + "+", CHALLENGE)).isFalse();
    }

    @Test
    void wellFormedChallengeIs43Base64UrlCharacters() {
        assertThat(Pkce.isWellFormedChallenge(CHALLENGE)).isTrue();
        assertThat(Pkce.isWellFormedChallenge(CHALLENGE + "=")).isFalse();
        assertThat(Pkce.isWellFormedChallenge("plain")).isFalse();
        assertThat(Pkce.isWellFormedChallenge(null)).isFalse();
    }
}
