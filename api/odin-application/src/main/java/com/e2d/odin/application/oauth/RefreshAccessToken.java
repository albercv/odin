package com.e2d.odin.application.oauth;

import com.e2d.odin.application.port.OAuthRepository;
import com.e2d.odin.application.port.SecretHasher;
import com.e2d.odin.domain.oauth.OAuthGrant;
import com.e2d.odin.domain.oauth.OAuthToken;
import com.e2d.odin.domain.oauth.TokenKind;
import com.e2d.odin.domain.shared.UnauthorizedException;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

/**
 * Refresco con rotación (grant_type=refresh_token): cada token de refresco vale una vez. Si llega uno ya usado,
 * alguien lo ha copiado y se anula toda la autorización (OAuth 2.1, 4.3.1).
 */
public class RefreshAccessToken {

    private final OAuthSettings settings;
    private final OAuthRepository repository;
    private final SecretHasher secrets;
    private final TokenMinter minter;
    private final ResolveGrantActor grants;
    private final Clock clock;

    public RefreshAccessToken(OAuthSettings settings, OAuthRepository repository, SecretHasher secrets,
            TokenMinter minter, ResolveGrantActor grants, Clock clock) {
        this.settings = settings;
        this.repository = repository;
        this.secrets = secrets;
        this.minter = minter;
        this.grants = grants;
        this.clock = clock;
    }

    public TokenPair execute(String refreshToken, String clientId, Optional<String> resource) {
        settings.resourceFor(resource);
        Instant now = clock.instant();
        OAuthToken token = Optional.ofNullable(refreshToken).filter(t -> t.startsWith(OAuthTokens.REFRESH))
                .flatMap(t -> repository.findToken(secrets.hash(t))).filter(t -> t.kind() == TokenKind.REFRESH)
                .orElseThrow(OAuthError::invalidGrant);
        OAuthGrant grant = repository.findGrant(token.grantId()).filter(OAuthGrant::active)
                .filter(g -> g.clientId().equals(clientId)).orElseThrow(OAuthError::invalidGrant);
        if (token.usedAt().isPresent() || !now.isBefore(token.expiresAt())) {
            revokeIfReused(token, now);
            throw OAuthError.invalidGrant();
        }
        if (!repository.markTokenUsed(token.id(), now)) {
            repository.revokeGrant(grant.id(), now);
            throw OAuthError.invalidGrant();
        }
        requireActivePerson(grant);
        return minter.mint(grant);
    }

    private void revokeIfReused(OAuthToken token, Instant now) {
        if (token.usedAt().isPresent()) {
            repository.revokeGrant(token.grantId(), now);
        }
    }

    private void requireActivePerson(OAuthGrant grant) {
        try {
            grants.execute(grant.id());
        } catch (UnauthorizedException e) {
            throw OAuthError.invalidGrant();
        }
    }
}
