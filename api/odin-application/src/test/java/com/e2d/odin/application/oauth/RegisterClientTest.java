package com.e2d.odin.application.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.e2d.odin.application.fake.SequenceTokenGenerator;
import com.e2d.odin.domain.shared.NotFoundException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RegisterClientTest {

    private final OAuthFixture f = new OAuthFixture();
    private final RegisterClient register = new RegisterClient(f.settings, new SequenceTokenGenerator());

    @Test
    void registersAllowedRedirect() {
        RegisteredClient client = register.execute(List.of(OAuthFixture.CALLBACK), Optional.of("none"));
        assertThat(client.clientId()).startsWith("odin-client-");
        assertThat(client.redirectUris()).containsExactly(OAuthFixture.CALLBACK);
        assertThat(register.execute(List.of(OAuthFixture.CALLBACK), Optional.empty()).clientId())
                .isNotEqualTo(client.clientId());
    }

    @Test
    void rejectsRedirectNotInAllowlist() {
        assertThatThrownBy(() -> register.execute(List.of(OAuthFixture.CALLBACK, "https://evil.test/cb"),
                Optional.empty())).isInstanceOf(OAuthError.class).extracting("error").isEqualTo("invalid_redirect_uri");
    }

    @Test
    void rejectsEmptyRedirects() {
        assertThatThrownBy(() -> register.execute(List.of(), Optional.empty()))
                .isInstanceOf(OAuthError.class).extracting("error").isEqualTo("invalid_redirect_uri");
        assertThatThrownBy(() -> register.execute(null, Optional.empty()))
                .isInstanceOf(OAuthError.class).extracting("error").isEqualTo("invalid_redirect_uri");
    }

    @Test
    void rejectsClientSecretAuthMethod() {
        assertThatThrownBy(() -> register.execute(List.of(OAuthFixture.CALLBACK), Optional.of("client_secret_post")))
                .isInstanceOf(OAuthError.class).extracting("error").isEqualTo("invalid_client_metadata");
    }

    @Test
    void rejectsWhenOAuthIsOff() {
        OAuthSettings off = new OAuthSettings(Optional.empty(), List.of(OAuthFixture.CALLBACK), Duration.ofHours(1),
                Duration.ofDays(30));
        assertThatThrownBy(() -> new RegisterClient(off, new SequenceTokenGenerator())
                .execute(List.of(OAuthFixture.CALLBACK), Optional.empty())).isInstanceOf(NotFoundException.class);
    }
}
