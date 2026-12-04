package com.e2d.odin.application.oauth;

import com.e2d.odin.application.identity.ResolveActor;
import com.e2d.odin.application.port.AccessKeyRepository;
import com.e2d.odin.application.port.OAuthRepository;
import com.e2d.odin.domain.identity.AccessKey;
import com.e2d.odin.domain.identity.Actor;
import com.e2d.odin.domain.oauth.OAuthGrant;
import com.e2d.odin.domain.shared.UnauthorizedException;
import java.util.UUID;

/**
 * La persona de una autorización, comprobada en cada llamada: autorización vigente, clave sin retirar y persona
 * activa en esa empresa. Si el administrador retira la clave o quita a la persona, la autorización deja de valer.
 */
public class ResolveGrantActor {

    private final OAuthRepository repository;
    private final AccessKeyRepository keys;
    private final ResolveActor actors;

    public ResolveGrantActor(OAuthRepository repository, AccessKeyRepository keys, ResolveActor actors) {
        this.repository = repository;
        this.keys = keys;
        this.actors = actors;
    }

    public Actor execute(UUID grantId) {
        OAuthGrant grant = repository.findGrant(grantId).filter(OAuthGrant::active)
                .orElseThrow(ResolveGrantActor::unauthorized);
        AccessKey key = keys.findById(grant.accessKeyId()).filter(k -> k.revokedAt().isEmpty())
                .orElseThrow(ResolveGrantActor::unauthorized);
        return actors.worker(key.userId(), key.companyId());
    }

    private static UnauthorizedException unauthorized() {
        return new UnauthorizedException(ResolveActor.INVALID_CREDENTIALS);
    }
}
