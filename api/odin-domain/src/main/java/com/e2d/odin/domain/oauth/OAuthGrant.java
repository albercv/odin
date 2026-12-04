package com.e2d.odin.domain.oauth;

import com.e2d.odin.domain.shared.AccessKeyId;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Una autorización: la familia de tokens que nace al canjear un código. Actúa como la persona de la clave. */
public record OAuthGrant(UUID id, AccessKeyId accessKeyId, String clientId, String resource, Instant createdAt,
        Optional<Instant> revokedAt) {

    public boolean active() {
        return revokedAt.isEmpty();
    }
}
