package com.e2d.odin.bootstrap;

import static com.e2d.odin.bootstrap.ApiClient.map;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Lo que una instalación publicada no enseña: la documentación de la API y el alta por el proxy (encargo 38). */
class PublishedDefaultsIT extends AbstractIT {

    @LocalServerPort int port;

    @Test
    void apiDocumentationIsOffByDefault() {
        ApiClient api = new ApiClient(port);
        for (String path : List.of("/v1/openapi.json", "/v1/docs", "/v1/swagger-ui/index.html")) {
            assertThat(api.get(path).status()).as(path).isEqualTo(404);
        }
    }

    @Test
    void setupRoutesThroughAProxyAre404OnARealServer() {
        ApiClient api = new ApiClient("127.0.0.1", port);
        var recover = map("setupToken", "otro", "newPassword", "clave-nueva-1234");

        assertThat(api.post("/v1/setup", map("setupToken", "otro", "groupName", "Grupo", "adminName", "Ana",
                "adminEmail", "ana@ejemplo.test", "password", "clave-muy-larga-1"), "X-Forwarded-For", "203.0.113.7")
                .status()).isEqualTo(404);
        assertThat(api.post("/v1/setup/admin-password", recover, "X-Forwarded-For", "203.0.113.7").status())
                .isEqualTo(404);
        assertThat(api.post("/v1/setup/admin-password", recover).status()).isEqualTo(403);
    }
}
