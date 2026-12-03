package com.e2d.odin.bootstrap;

import static com.e2d.odin.bootstrap.ApiClient.map;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Sin ODIN_OAUTH_ISSUER el conector no existe: ni metadatos, ni página, ni canje, ni ruta interna. */
class OAuthOffIT extends AbstractIT {

    @LocalServerPort int port;

    @Test
    void everythingIs404WithoutIssuer() {
        ApiClient api = new ApiClient(port);
        assertThat(api.get("/.well-known/oauth-authorization-server").status()).isEqualTo(404);
        assertThat(api.get("/.well-known/oauth-protected-resource").status()).isEqualTo(404);
        assertThat(api.get("/.well-known/oauth-protected-resource/mcp").status()).isEqualTo(404);
        assertThat(api.get("/oauth/authorize?response_type=code&client_id=c&redirect_uri="
                + "https%3A%2F%2Fclaude.ai%2Fapi%2Fmcp%2Fauth_callback").status()).isEqualTo(404);
        assertThat(api.post("/oauth/register", map("redirect_uris",
                List.of("https://claude.ai/api/mcp/auth_callback"))).status()).isEqualTo(404);
        assertThat(api.form("/oauth/token", Map.of("grant_type", "refresh_token", "refresh_token", "odin-rt_x"))
                .status()).isEqualTo(404);
        assertThat(api.post("/internal/oauth/introspect", map("token", "odin-at_x"), "X-Odin-Internal", "algo")
                .status()).isEqualTo(404);
    }
}
