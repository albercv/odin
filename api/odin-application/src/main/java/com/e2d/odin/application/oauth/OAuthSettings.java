package com.e2d.odin.application.oauth;

import com.e2d.odin.domain.shared.NotFoundException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * El emisor público del conector (sin él, OAuth está apagado), las direcciones de vuelta permitidas (solo https o
 * localhost) y la duración de los tokens.
 */
public record OAuthSettings(Optional<String> configuredIssuer, List<String> redirectUris, Duration accessTtl,
        Duration refreshTtl) {

    private static final Set<String> LOOPBACK = Set.of("localhost", "127.0.0.1", "[::1]");

    public OAuthSettings {
        configuredIssuer = configuredIssuer.map(String::strip).filter(s -> !s.isEmpty())
                .map(s -> s.replaceAll("/+$", ""));
        redirectUris = redirectUris.stream().map(String::strip).filter(OAuthSettings::isSafeRedirect).toList();
    }

    public boolean enabled() {
        return configuredIssuer.isPresent();
    }

    public String issuer() {
        return configuredIssuer.orElseThrow(() -> new NotFoundException("No encontrado"));
    }

    public String resource() {
        return issuer() + "/mcp";
    }

    /** El recurso pedido, que si viene tiene que ser el de este servidor (RFC 8707); si no viene, el de este servidor. */
    public String resourceFor(Optional<String> requested) {
        String own = resource();
        if (requested.isPresent() && !requested.get().equals(own)) {
            throw new OAuthError("invalid_target", "El recurso pedido no es este Odín.");
        }
        return own;
    }

    public boolean allowsRedirect(String uri) {
        return uri != null && redirectUris.contains(uri);
    }

    private static boolean isSafeRedirect(String uri) {
        try {
            URI parsed = URI.create(uri);
            String scheme = Objects.requireNonNullElse(parsed.getScheme(), "");
            return parsed.getHost() != null && parsed.getFragment() == null
                    && ("https".equals(scheme) || "http".equals(scheme) && LOOPBACK.contains(parsed.getHost()));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
