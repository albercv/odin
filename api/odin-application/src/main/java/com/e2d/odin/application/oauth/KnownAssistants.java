package com.e2d.odin.application.oauth;

import java.util.Map;
import java.util.Optional;

/**
 * Las IAs cuya dirección de vuelta conoce Odín, para nombrarlas en la página de la clave. Conocerla no la permite: eso
 * lo decide la lista de vueltas.
 */
public final class KnownAssistants {

    private static final Map<String, String> NAMES = Map.of(
            "https://claude.ai/api/mcp/auth_callback", "Claude",
            "https://chatgpt.com/connector_platform_oauth_redirect", "ChatGPT");

    private KnownAssistants() {
    }

    public static Optional<String> nameFor(String redirectUri) {
        return Optional.ofNullable(redirectUri).map(NAMES::get);
    }
}
