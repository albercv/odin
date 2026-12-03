package com.e2d.odin.domain.oauth;

import com.e2d.odin.domain.shared.AccessKeyId;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Código de autorización de un solo uso, atado al cliente, la vuelta, el reto PKCE, el recurso y la clave. */
public record AuthorizationCode(UUID id, String codeHash, AccessKeyId accessKeyId, String clientId,
        String redirectUri, String codeChallenge, String resource, Instant expiresAt, Optional<Instant> usedAt,
        Optional<UUID> grantId) {

    public boolean expiredAt(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
