package com.e2d.odin.application.oauth;

import com.e2d.odin.application.identity.ResolveActor;
import com.e2d.odin.application.port.AuditLog;
import com.e2d.odin.application.port.IdGenerator;
import com.e2d.odin.application.port.OAuthRepository;
import com.e2d.odin.application.port.SecretHasher;
import com.e2d.odin.application.port.TokenGenerator;
import com.e2d.odin.domain.audit.AuditAction;
import com.e2d.odin.domain.audit.AuditEntry;
import com.e2d.odin.domain.identity.AccessKey;
import com.e2d.odin.domain.identity.Actor;
import com.e2d.odin.domain.oauth.AuthorizationCode;
import com.e2d.odin.domain.oauth.Pkce;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;

/** La página de entrada: el trabajador pega su clave y recibe un código de un solo uso para su IA. */
public class AuthorizeWithAccessKey {

    private static final Duration CODE_TTL = Duration.ofMinutes(5);

    private final OAuthSettings settings;
    private final ResolveActor actors;
    private final OAuthRepository repository;
    private final SecretHasher secrets;
    private final TokenGenerator tokens;
    private final IdGenerator ids;
    private final Clock clock;
    private final AuditLog audit;

    public AuthorizeWithAccessKey(OAuthSettings settings, ResolveActor actors, OAuthRepository repository,
            SecretHasher secrets, TokenGenerator tokens, IdGenerator ids, Clock clock, AuditLog audit) {
        this.settings = settings;
        this.actors = actors;
        this.repository = repository;
        this.secrets = secrets;
        this.tokens = tokens;
        this.ids = ids;
        this.clock = clock;
        this.audit = audit;
    }

    /** Sin cliente o con una vuelta no permitida no se puede redirigir: es un error de la propia página. */
    public void checkRedirect(AuthorizationRequest request) {
        settings.issuer();
        if (isBlank(request.clientId()) || !settings.allowsRedirect(request.redirectUri())) {
            throw new OAuthError("invalid_request", "La dirección de vuelta o el cliente no son válidos.");
        }
    }

    /** Los demás errores vuelven a la IA del trabajador por la dirección de vuelta. */
    public void checkRequest(AuthorizationRequest request) {
        checkRedirect(request);
        if (!"code".equals(request.responseType())) {
            throw new OAuthError("unsupported_response_type", "Solo se admite response_type=code.");
        }
        if (!"S256".equals(request.codeChallengeMethod()) || !Pkce.isWellFormedChallenge(request.codeChallenge())) {
            throw new OAuthError("invalid_request", "Hace falta PKCE con S256.");
        }
        settings.resourceFor(request.resource());
    }

    public String execute(AuthorizationRequest request, String plainKey) {
        checkRequest(request);
        AccessKey key = actors.accessKey(plainKey);
        Actor actor = actors.worker(key.userId(), key.companyId());
        String code = OAuthTokens.newToken(OAuthTokens.CODE, tokens);
        repository.saveCode(new AuthorizationCode(ids.newId(), secrets.hash(code), key.id(), request.clientId(),
                request.redirectUri(), request.codeChallenge(), settings.resource(),
                clock.instant().plus(CODE_TTL), Optional.empty(), Optional.empty()));
        audit.record(AuditEntry.by(actor, AuditAction.OAUTH_CONNECTED).onCompany(key.companyId())
                .with("prefix", key.prefix()).with("redirectHost", URI.create(request.redirectUri()).getHost()));
        return code;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
