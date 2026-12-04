package com.e2d.odin.application.oauth;

import com.e2d.odin.application.port.IdGenerator;
import com.e2d.odin.application.port.OAuthRepository;
import com.e2d.odin.application.port.SecretHasher;
import com.e2d.odin.application.port.TokenGenerator;
import com.e2d.odin.domain.oauth.OAuthGrant;
import com.e2d.odin.domain.oauth.OAuthToken;
import com.e2d.odin.domain.oauth.TokenKind;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

/** Emite un token de acceso y uno de refresco para una autorización; guarda solo sus huellas. */
public class TokenMinter {

    private final OAuthSettings settings;
    private final OAuthRepository repository;
    private final SecretHasher secrets;
    private final TokenGenerator tokens;
    private final IdGenerator ids;
    private final Clock clock;

    public TokenMinter(OAuthSettings settings, OAuthRepository repository, SecretHasher secrets,
            TokenGenerator tokens, IdGenerator ids, Clock clock) {
        this.settings = settings;
        this.repository = repository;
        this.secrets = secrets;
        this.tokens = tokens;
        this.ids = ids;
        this.clock = clock;
    }

    TokenPair mint(OAuthGrant grant) {
        String access = save(grant, TokenKind.ACCESS, OAuthTokens.ACCESS, settings.accessTtl());
        String refresh = save(grant, TokenKind.REFRESH, OAuthTokens.REFRESH, settings.refreshTtl());
        return new TokenPair(access, refresh, settings.accessTtl().toSeconds());
    }

    private String save(OAuthGrant grant, TokenKind kind, String start, Duration ttl) {
        String value = OAuthTokens.newToken(start, tokens);
        repository.saveToken(new OAuthToken(ids.newId(), grant.id(), kind, secrets.hash(value),
                clock.instant().plus(ttl), Optional.empty()));
        return value;
    }
}
