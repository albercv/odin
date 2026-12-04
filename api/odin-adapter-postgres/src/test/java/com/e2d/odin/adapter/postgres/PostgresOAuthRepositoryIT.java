package com.e2d.odin.adapter.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import com.e2d.odin.domain.identity.AccessKey;
import com.e2d.odin.domain.oauth.AuthorizationCode;
import com.e2d.odin.domain.oauth.OAuthGrant;
import com.e2d.odin.domain.oauth.OAuthToken;
import com.e2d.odin.domain.oauth.TokenKind;
import com.e2d.odin.domain.shared.AccessKeyId;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.Test;

class PostgresOAuthRepositoryIT extends AbstractPostgresIT {

    private final PostgresAccessKeyRepository keys = new PostgresAccessKeyRepository(tx);
    private final PostgresOAuthRepository oauth = new PostgresOAuthRepository(tx);

    private AccessKeyId newKey() {
        CompanyId company = newCompany();
        UserId user = newUser(company);
        AccessKey key = new AccessKey(new AccessKeyId(UUID.randomUUID()), user, company, "portátil",
                UUID.randomUUID().toString().substring(0, 8), "h", NOW, Optional.empty());
        keys.save(key);
        return key.id();
    }

    private OAuthGrant newGrant() {
        OAuthGrant grant = new OAuthGrant(UUID.randomUUID(), newKey(), "odin-client-a", "https://odin.test/mcp", NOW,
                Optional.empty());
        oauth.saveGrant(grant);
        return grant;
    }

    private OAuthToken newToken(OAuthGrant grant, TokenKind kind) {
        OAuthToken token = new OAuthToken(UUID.randomUUID(), grant.id(), kind, "h:" + UUID.randomUUID(),
                NOW.plusSeconds(3600), Optional.empty());
        oauth.saveToken(token);
        return token;
    }

    @Test
    void savesAndFindsCodeGrantAndTokenByHash() {
        AuthorizationCode code = new AuthorizationCode(UUID.randomUUID(), "h:code", newKey(), "odin-client-a",
                "https://claude.ai/api/mcp/auth_callback", "reto", "https://odin.test/mcp", NOW.plusSeconds(300),
                Optional.empty(), Optional.empty());
        oauth.saveCode(code);
        OAuthGrant grant = newGrant();
        OAuthToken token = newToken(grant, TokenKind.REFRESH);
        assertThat(oauth.findCode("h:code")).contains(code);
        assertThat(oauth.findCode("h:otro")).isEmpty();
        assertThat(oauth.findGrant(grant.id())).contains(grant);
        assertThat(oauth.findToken(token.tokenHash())).contains(token);
        assertThat(oauth.findToken("h:otro")).isEmpty();
    }

    @Test
    void markCodeUsedOnlyOnce() {
        AuthorizationCode code = new AuthorizationCode(UUID.randomUUID(), "h:once", newKey(), "c", "https://x.test",
                "reto", "https://odin.test/mcp", NOW.plusSeconds(300), Optional.empty(), Optional.empty());
        oauth.saveCode(code);
        OAuthGrant grant = newGrant();
        assertThat(oauth.markCodeUsed(code.id(), grant.id(), NOW)).isTrue();
        assertThat(oauth.markCodeUsed(code.id(), grant.id(), NOW.plusSeconds(1))).isFalse();
        AuthorizationCode used = oauth.findCode("h:once").orElseThrow();
        assertThat(used.usedAt()).contains(NOW);
        assertThat(used.grantId()).contains(grant.id());
    }

    @Test
    void markTokenUsedOnlyOnce() {
        OAuthToken token = newToken(newGrant(), TokenKind.REFRESH);
        assertThat(oauth.markTokenUsed(token.id(), NOW)).isTrue();
        assertThat(oauth.markTokenUsed(token.id(), NOW)).isFalse();
        assertThat(oauth.findToken(token.tokenHash()).orElseThrow().usedAt()).contains(NOW);
    }

    @Test
    void concurrentRotationLetsOnlyOneWin() {
        OAuthToken token = newToken(newGrant(), TokenKind.REFRESH);
        CyclicBarrier start = new CyclicBarrier(2);
        List<CompletableFuture<Boolean>> racers = List.of(race(token, start), race(token, start));
        assertThat(racers.stream().map(CompletableFuture::join).filter(Boolean::booleanValue)).hasSize(1);
    }

    private CompletableFuture<Boolean> race(OAuthToken token, CyclicBarrier start) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                start.await();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return oauth.markTokenUsed(token.id(), Instant.now());
        });
    }

    @Test
    void revokeGrantSetsRevokedAtOnce() {
        OAuthGrant grant = newGrant();
        oauth.revokeGrant(grant.id(), NOW);
        oauth.revokeGrant(grant.id(), NOW.plusSeconds(60));
        assertThat(oauth.findGrant(grant.id()).orElseThrow().revokedAt()).contains(NOW);
    }
}
