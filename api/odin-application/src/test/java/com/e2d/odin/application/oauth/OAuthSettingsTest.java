package com.e2d.odin.application.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.e2d.odin.domain.shared.NotFoundException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OAuthSettingsTest {

    private static final String CALLBACK = "https://claude.ai/api/mcp/auth_callback";

    private static OAuthSettings with(Optional<String> issuer, List<String> redirects) {
        return new OAuthSettings(issuer, redirects, Duration.ofHours(1), Duration.ofDays(30));
    }

    @Test
    void allowsOnlyExactRedirect() {
        OAuthSettings settings = with(Optional.of("https://odin.test"), List.of(CALLBACK));
        assertThat(settings.allowsRedirect(CALLBACK)).isTrue();
        assertThat(settings.allowsRedirect(CALLBACK + "/")).isFalse();
        assertThat(settings.allowsRedirect(CALLBACK.replace("auth_callback", "AUTH_CALLBACK"))).isFalse();
        assertThat(settings.allowsRedirect("https://evil.test/api/mcp/auth_callback")).isFalse();
        assertThat(settings.allowsRedirect(null)).isFalse();
    }

    @Test
    void dropsRedirectsThatAreNeitherHttpsNorLoopback() {
        OAuthSettings settings = with(Optional.of("https://odin.test"), List.of("http://claude.ai/cb",
                "http://127.0.0.1:9/cb", "http://localhost/cb", "javascript:alert(1)", " "));
        assertThat(settings.redirectUris()).containsExactly("http://127.0.0.1:9/cb", "http://localhost/cb");
    }

    @Test
    void resourceIsIssuerPlusMcp() {
        assertThat(with(Optional.of("https://odin.test/"), List.of(CALLBACK)).resource())
                .isEqualTo("https://odin.test/mcp");
        assertThat(with(Optional.of("https://odin.test/"), List.of(CALLBACK)).issuer()).isEqualTo("https://odin.test");
    }

    @Test
    void offWhenIssuerEmpty() {
        OAuthSettings off = with(Optional.of("  "), List.of(CALLBACK));
        assertThat(off.enabled()).isFalse();
        assertThatThrownBy(off::issuer).isInstanceOf(NotFoundException.class);
        assertThat(with(Optional.empty(), List.of(CALLBACK)).enabled()).isFalse();
    }
}
