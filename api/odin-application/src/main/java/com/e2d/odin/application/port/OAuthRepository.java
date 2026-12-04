package com.e2d.odin.application.port;

import com.e2d.odin.domain.oauth.AuthorizationCode;
import com.e2d.odin.domain.oauth.OAuthGrant;
import com.e2d.odin.domain.oauth.OAuthToken;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Códigos, autorizaciones y tokens de OAuth. Se buscan por la huella del valor; los valores no se guardan. */
public interface OAuthRepository {

    void saveCode(AuthorizationCode code);

    Optional<AuthorizationCode> findCode(String codeHash);

    /** Marca el código como usado por esa autorización si nadie lo había usado; dice si lo ha marcado. */
    boolean markCodeUsed(UUID codeId, UUID grantId, Instant at);

    void saveGrant(OAuthGrant grant);

    Optional<OAuthGrant> findGrant(UUID id);

    void revokeGrant(UUID id, Instant at);

    void saveToken(OAuthToken token);

    Optional<OAuthToken> findToken(String tokenHash);

    /** Marca el token como usado si nadie lo había usado; dice si lo ha marcado. */
    boolean markTokenUsed(UUID tokenId, Instant at);
}
