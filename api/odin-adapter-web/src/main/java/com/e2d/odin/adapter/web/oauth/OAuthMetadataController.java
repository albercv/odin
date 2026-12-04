package com.e2d.odin.adapter.web.oauth;

import com.e2d.odin.application.oauth.OAuthSettings;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Metadatos del servidor de autorización (RFC 8414) y del recurso protegido, el MCP (RFC 9728). */
@Hidden
@RestController
public class OAuthMetadataController {

    private final OAuthSettings settings;

    public OAuthMetadataController(OAuthSettings settings) {
        this.settings = settings;
    }

    @GetMapping("/.well-known/oauth-authorization-server")
    public Map<String, Object> authorizationServer() {
        String issuer = settings.issuer();
        return Map.of("issuer", issuer,
                "authorization_endpoint", issuer + "/oauth/authorize",
                "token_endpoint", issuer + "/oauth/token",
                "registration_endpoint", issuer + "/oauth/register",
                "response_types_supported", List.of("code"),
                "grant_types_supported", List.of("authorization_code", "refresh_token"),
                "code_challenge_methods_supported", List.of("S256"),
                "token_endpoint_auth_methods_supported", List.of("none"),
                "authorization_response_iss_parameter_supported", true);
    }

    @GetMapping({"/.well-known/oauth-protected-resource", "/.well-known/oauth-protected-resource/mcp"})
    public Map<String, Object> protectedResource() {
        return Map.of("resource", settings.resource(),
                "authorization_servers", List.of(settings.issuer()),
                "bearer_methods_supported", List.of("header"),
                "resource_name", "Odín");
    }
}
