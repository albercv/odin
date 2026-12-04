package com.e2d.odin.domain.oauth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Token de acceso o de refresco de una autorización. Solo se guarda su huella. */
public record OAuthToken(UUID id, UUID grantId, TokenKind kind, String tokenHash, Instant expiresAt,
        Optional<Instant> usedAt) {

    public boolean usableAt(Instant now) {
        return usedAt.isEmpty() && now.isBefore(expiresAt);
    }
}
