package com.e2d.odin.application.oauth;

import com.e2d.odin.application.port.IdGenerator;
import com.e2d.odin.application.port.OAuthRepository;
import com.e2d.odin.application.port.SecretHasher;
import com.e2d.odin.domain.oauth.AuthorizationCode;
import com.e2d.odin.domain.oauth.OAuthGrant;
import com.e2d.odin.domain.oauth.Pkce;
import com.e2d.odin.domain.shared.UnauthorizedException;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Canje del código (grant_type=authorization_code): nace la autorización con su primer par de tokens. */
public class ExchangeAuthorizationCode {

    private final OAuthSettings settings;
    private final OAuthRepository repository;
    private final SecretHasher secrets;
    private final TokenMinter minter;
    private final ResolveGrantActor grants;
    private final IdGenerator ids;
    private final Clock clock;

    public ExchangeAuthorizationCode(OAuthSettings settings, OAuthRepository repository, SecretHasher secrets,
            TokenMinter minter, ResolveGrantActor grants, IdGenerator ids, Clock clock) {
        this.settings = settings;
        this.repository = repository;
        this.secrets = secrets;
        this.minter = minter;
        this.grants = grants;
        this.ids = ids;
        this.clock = clock;
    }

    public TokenPair execute(String code, String clientId, String redirectUri, String codeVerifier,
            Optional<String> resource) {
        settings.resourceFor(resource);
        Instant now = clock.instant();
        AuthorizationCode stored = findUsable(code, now);
        boolean bound = stored.clientId().equals(clientId) && stored.redirectUri().equals(redirectUri)
                && Pkce.matches(codeVerifier, stored.codeChallenge());
        if (!bound) {
            throw OAuthError.invalidGrant();
        }
        OAuthGrant grant = new OAuthGrant(ids.newId(), stored.accessKeyId(), clientId, stored.resource(), now,
                Optional.empty());
        repository.saveGrant(grant);
        if (!repository.markCodeUsed(stored.id(), grant.id(), now)) {
            repository.revokeGrant(grant.id(), now);
            throw OAuthError.invalidGrant();
        }
        requireActivePerson(grant.id());
        return minter.mint(grant);
    }

    /** Un código ya usado anula la autorización que nació de él (RFC 6749, 4.1.2). */
    private AuthorizationCode findUsable(String code, Instant now) {
        AuthorizationCode stored = Optional.ofNullable(code).filter(c -> c.startsWith(OAuthTokens.CODE))
                .flatMap(c -> repository.findCode(secrets.hash(c))).orElseThrow(OAuthError::invalidGrant);
        if (stored.usedAt().isPresent()) {
            stored.grantId().ifPresent(id -> repository.revokeGrant(id, now));
            throw OAuthError.invalidGrant();
        }
        if (stored.expiredAt(now)) {
            throw OAuthError.invalidGrant();
        }
        return stored;
    }

    private void requireActivePerson(UUID grantId) {
        try {
            grants.execute(grantId);
        } catch (UnauthorizedException e) {
            repository.revokeGrant(grantId, clock.instant());
            throw OAuthError.invalidGrant();
        }
    }
}
