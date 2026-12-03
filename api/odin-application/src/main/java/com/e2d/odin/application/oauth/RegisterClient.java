package com.e2d.odin.application.oauth;

import com.e2d.odin.application.port.TokenGenerator;
import java.util.List;
import java.util.Optional;

/**
 * Registro dinámico (RFC 7591) que no guarda nada: comprueba que todas las vueltas están permitidas y da un
 * {@code client_id}. La frontera de seguridad es la lista de vueltas, no la identidad del cliente.
 */
public class RegisterClient {

    private static final int CLIENT_ID_BYTES = 16;

    private final OAuthSettings settings;
    private final TokenGenerator tokens;

    public RegisterClient(OAuthSettings settings, TokenGenerator tokens) {
        this.settings = settings;
        this.tokens = tokens;
    }

    public RegisteredClient execute(List<String> redirectUris, Optional<String> authMethod) {
        settings.issuer();
        if (redirectUris == null || redirectUris.isEmpty() || !redirectUris.stream().allMatch(settings::allowsRedirect)) {
            throw new OAuthError("invalid_redirect_uri", "Alguna dirección de vuelta no está permitida en este Odín.");
        }
        if (authMethod.filter(method -> !"none".equals(method)).isPresent()) {
            throw new OAuthError("invalid_client_metadata", "Solo se admiten clientes públicos (none).");
        }
        return new RegisteredClient("odin-client-" + tokens.randomToken(CLIENT_ID_BYTES), List.copyOf(redirectUris));
    }
}
