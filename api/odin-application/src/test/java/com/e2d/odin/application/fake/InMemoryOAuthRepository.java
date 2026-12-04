package com.e2d.odin.application.fake;

import com.e2d.odin.application.port.OAuthRepository;
import com.e2d.odin.domain.oauth.AuthorizationCode;
import com.e2d.odin.domain.oauth.OAuthGrant;
import com.e2d.odin.domain.oauth.OAuthToken;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class InMemoryOAuthRepository implements OAuthRepository {

    private final Map<UUID, AuthorizationCode> codes = new ConcurrentHashMap<>();
    private final Map<UUID, OAuthGrant> grants = new ConcurrentHashMap<>();
    private final Map<UUID, OAuthToken> tokens = new ConcurrentHashMap<>();

    @Override
    public void saveCode(AuthorizationCode code) {
        codes.put(code.id(), code);
    }

    @Override
    public Optional<AuthorizationCode> findCode(String codeHash) {
        return codes.values().stream().filter(c -> c.codeHash().equals(codeHash)).findFirst();
    }

    @Override
    public synchronized boolean markCodeUsed(UUID codeId, UUID grantId, Instant at) {
        AuthorizationCode c = codes.get(codeId);
        if (c == null || c.usedAt().isPresent()) {
            return false;
        }
        codes.put(codeId, new AuthorizationCode(c.id(), c.codeHash(), c.accessKeyId(), c.clientId(), c.redirectUri(),
                c.codeChallenge(), c.resource(), c.expiresAt(), Optional.of(at), Optional.of(grantId)));
        return true;
    }

    @Override
    public void saveGrant(OAuthGrant grant) {
        grants.put(grant.id(), grant);
    }

    @Override
    public Optional<OAuthGrant> findGrant(UUID id) {
        return Optional.ofNullable(grants.get(id));
    }

    @Override
    public void revokeGrant(UUID id, Instant at) {
        grants.computeIfPresent(id, (k, g) -> g.active() ? new OAuthGrant(g.id(), g.accessKeyId(), g.clientId(),
                g.resource(), g.createdAt(), Optional.of(at)) : g);
    }

    @Override
    public void saveToken(OAuthToken token) {
        tokens.put(token.id(), token);
    }

    @Override
    public Optional<OAuthToken> findToken(String tokenHash) {
        return tokens.values().stream().filter(t -> t.tokenHash().equals(tokenHash)).findFirst();
    }

    @Override
    public synchronized boolean markTokenUsed(UUID tokenId, Instant at) {
        OAuthToken t = tokens.get(tokenId);
        if (t == null || t.usedAt().isPresent()) {
            return false;
        }
        tokens.put(tokenId, new OAuthToken(t.id(), t.grantId(), t.kind(), t.tokenHash(), t.expiresAt(),
                Optional.of(at)));
        return true;
    }
}
