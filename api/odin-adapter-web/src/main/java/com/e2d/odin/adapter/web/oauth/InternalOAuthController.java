package com.e2d.odin.adapter.web.oauth;

import com.e2d.odin.adapter.web.security.InternalCaller;
import com.e2d.odin.application.identity.ResolveActor;
import com.e2d.odin.application.oauth.IntrospectAccessToken;
import com.e2d.odin.application.oauth.OAuthSettings;
import com.e2d.odin.domain.shared.UnauthorizedException;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Solo para el MCP remoto, por la red interna: dice si un token de acceso vale y de qué permiso es. El proxy del panel
 * no publica esta ruta.
 */
@Hidden
@RestController
public class InternalOAuthController {

    public record IntrospectionRequest(String token) {
    }

    private final OAuthSettings settings;
    private final InternalCaller internal;
    private final IntrospectAccessToken introspect;

    public InternalOAuthController(OAuthSettings settings, InternalCaller internal, IntrospectAccessToken introspect) {
        this.settings = settings;
        this.internal = internal;
        this.introspect = introspect;
    }

    @PostMapping("/internal/oauth/introspect")
    public Map<String, Object> introspect(@RequestBody IntrospectionRequest request, HttpServletRequest http) {
        settings.issuer();
        if (!internal.accepts(http)) {
            throw new UnauthorizedException(ResolveActor.INVALID_CREDENTIALS);
        }
        return introspect.execute(request.token()).<Map<String, Object>>map(id -> Map.of("active", true,
                "grantId", id)).orElse(Map.of("active", false));
    }
}
