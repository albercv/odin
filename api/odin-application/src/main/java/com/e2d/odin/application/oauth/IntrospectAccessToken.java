package com.e2d.odin.application.oauth;

import com.e2d.odin.application.port.OAuthRepository;
import com.e2d.odin.application.port.SecretHasher;
import com.e2d.odin.domain.oauth.OAuthToken;
import com.e2d.odin.domain.oauth.TokenKind;
import com.e2d.odin.domain.shared.UnauthorizedException;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

/** Para el MCP: la autorización de un token de acceso vigente, cuya persona sigue pudiendo entrar. */
public class IntrospectAccessToken {

    private final OAuthSettings settings;
    private final OAuthRepository repository;
    private final SecretHasher secrets;
    private final ResolveGrantActor grants;
    private final Clock clock;

    public IntrospectAccessToken(OAuthSettings settings, OAuthRepository repository, SecretHasher secrets,
            ResolveGrantActor grants, Clock clock) {
        this.settings = settings;
        this.repository = repository;
        this.secrets = secrets;
        this.grants = grants;
        this.clock = clock;
    }

    public Optional<UUID> execute(String accessToken) {
        settings.issuer();
        return Optional.ofNullable(accessToken).filter(t -> OAuthTokens.hasFormat(t, OAuthTokens.ACCESS))
                .flatMap(t -> repository.findToken(secrets.hash(t)))
                .filter(t -> t.kind() == TokenKind.ACCESS && t.usableAt(clock.instant()))
                .map(OAuthToken::grantId).filter(this::personCanEnter);
    }

    private boolean personCanEnter(UUID grantId) {
        try {
            grants.execute(grantId);
            return true;
        } catch (UnauthorizedException e) {
            return false;
        }
    }
}
