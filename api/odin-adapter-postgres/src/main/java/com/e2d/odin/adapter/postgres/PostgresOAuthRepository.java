package com.e2d.odin.adapter.postgres;

import com.e2d.odin.application.port.OAuthRepository;
import com.e2d.odin.domain.oauth.AuthorizationCode;
import com.e2d.odin.domain.oauth.OAuthGrant;
import com.e2d.odin.domain.oauth.OAuthToken;
import com.e2d.odin.domain.oauth.TokenKind;
import com.e2d.odin.domain.shared.AccessKeyId;
import com.e2d.odin.domain.shared.CompanyScope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Como las claves de trabajador: se lee y se escribe con ámbito de grupo porque se resuelve antes de tener ámbito. */
public class PostgresOAuthRepository implements OAuthRepository {

    private static final CompanyScope ALL = CompanyScope.all();
    private static final String CODE_COLUMNS = "id, code_hash, access_key_id, client_id, redirect_uri, code_challenge, "
            + "resource, expires_at, used_at, grant_id";
    private static final String GRANT_COLUMNS = "id, access_key_id, client_id, resource, created_at, revoked_at";
    private static final String TOKEN_COLUMNS = "id, grant_id, kind, token_hash, expires_at, used_at";

    private final ScopedTransactions tx;

    public PostgresOAuthRepository(ScopedTransactions tx) {
        this.tx = tx;
    }

    @Override
    public void saveCode(AuthorizationCode c) {
        tx.runInScope(ALL, jdbc -> jdbc.sql("INSERT INTO oauth_code (" + CODE_COLUMNS + ") VALUES (:id, :hash, :key, "
                + ":client, :redirect, :challenge, :resource, :expires, :used, :grant)")
                .param("id", c.id()).param("hash", c.codeHash()).param("key", c.accessKeyId().value())
                .param("client", c.clientId()).param("redirect", c.redirectUri()).param("challenge", c.codeChallenge())
                .param("resource", c.resource()).param("expires", Sql.ts(c.expiresAt()))
                .param("used", Sql.ts(c.usedAt())).param("grant", c.grantId().orElse(null), java.sql.Types.OTHER)
                .update());
    }

    @Override
    public Optional<AuthorizationCode> findCode(String codeHash) {
        return tx.inScope(ALL, jdbc -> jdbc.sql("SELECT " + CODE_COLUMNS + " FROM oauth_code WHERE code_hash = :hash")
                .param("hash", codeHash).query((rs, n) -> code(rs)).optional());
    }

    @Override
    public boolean markCodeUsed(UUID codeId, UUID grantId, Instant at) {
        return tx.inScope(ALL, jdbc -> jdbc.sql("UPDATE oauth_code SET used_at = :at, grant_id = :grant "
                + "WHERE id = :id AND used_at IS NULL").param("at", Sql.ts(at)).param("grant", grantId)
                .param("id", codeId).update()) == 1;
    }

    @Override
    public void saveGrant(OAuthGrant g) {
        tx.runInScope(ALL, jdbc -> jdbc.sql("INSERT INTO oauth_grant (" + GRANT_COLUMNS + ") VALUES (:id, :key, "
                + ":client, :resource, :created, :revoked)").param("id", g.id()).param("key", g.accessKeyId().value())
                .param("client", g.clientId()).param("resource", g.resource())
                .param("created", Sql.ts(g.createdAt())).param("revoked", Sql.ts(g.revokedAt())).update());
    }

    @Override
    public Optional<OAuthGrant> findGrant(UUID id) {
        return tx.inScope(ALL, jdbc -> jdbc.sql("SELECT " + GRANT_COLUMNS + " FROM oauth_grant WHERE id = :id")
                .param("id", id).query((rs, n) -> grant(rs)).optional());
    }

    @Override
    public void revokeGrant(UUID id, Instant at) {
        tx.runInScope(ALL, jdbc -> jdbc.sql("UPDATE oauth_grant SET revoked_at = :at WHERE id = :id "
                + "AND revoked_at IS NULL").param("at", Sql.ts(at)).param("id", id).update());
    }

    @Override
    public void saveToken(OAuthToken t) {
        tx.runInScope(ALL, jdbc -> jdbc.sql("INSERT INTO oauth_token (" + TOKEN_COLUMNS + ") VALUES (:id, :grant, "
                + ":kind, :hash, :expires, :used)").param("id", t.id()).param("grant", t.grantId())
                .param("kind", t.kind().name()).param("hash", t.tokenHash()).param("expires", Sql.ts(t.expiresAt()))
                .param("used", Sql.ts(t.usedAt())).update());
    }

    @Override
    public Optional<OAuthToken> findToken(String tokenHash) {
        return tx.inScope(ALL, jdbc -> jdbc.sql("SELECT " + TOKEN_COLUMNS + " FROM oauth_token WHERE token_hash = :hash")
                .param("hash", tokenHash).query((rs, n) -> token(rs)).optional());
    }

    @Override
    public boolean markTokenUsed(UUID tokenId, Instant at) {
        return tx.inScope(ALL, jdbc -> jdbc.sql("UPDATE oauth_token SET used_at = :at WHERE id = :id "
                + "AND used_at IS NULL").param("at", Sql.ts(at)).param("id", tokenId).update()) == 1;
    }

    private static AuthorizationCode code(ResultSet rs) throws SQLException {
        return new AuthorizationCode(Sql.uuid(rs, "id"), rs.getString("code_hash"),
                new AccessKeyId(Sql.uuid(rs, "access_key_id")), rs.getString("client_id"),
                rs.getString("redirect_uri"), rs.getString("code_challenge"), rs.getString("resource"),
                Sql.instant(rs, "expires_at"), Sql.optionalInstant(rs, "used_at"),
                Optional.ofNullable(Sql.uuid(rs, "grant_id")));
    }

    private static OAuthGrant grant(ResultSet rs) throws SQLException {
        return new OAuthGrant(Sql.uuid(rs, "id"), new AccessKeyId(Sql.uuid(rs, "access_key_id")),
                rs.getString("client_id"), rs.getString("resource"), Sql.instant(rs, "created_at"),
                Sql.optionalInstant(rs, "revoked_at"));
    }

    private static OAuthToken token(ResultSet rs) throws SQLException {
        return new OAuthToken(Sql.uuid(rs, "id"), Sql.uuid(rs, "grant_id"), TokenKind.valueOf(rs.getString("kind")),
                rs.getString("token_hash"), Sql.instant(rs, "expires_at"), Sql.optionalInstant(rs, "used_at"));
    }
}
