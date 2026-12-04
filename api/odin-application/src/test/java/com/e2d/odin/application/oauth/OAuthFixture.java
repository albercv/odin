package com.e2d.odin.application.oauth;

import com.e2d.odin.application.fake.FakeSecretHasher;
import com.e2d.odin.application.fake.InMemoryAccessKeyRepository;
import com.e2d.odin.application.fake.InMemoryAdminSessionRepository;
import com.e2d.odin.application.fake.InMemoryAuditLog;
import com.e2d.odin.application.fake.InMemoryMembershipRepository;
import com.e2d.odin.application.fake.InMemoryOAuthRepository;
import com.e2d.odin.application.fake.InMemoryUserRepository;
import com.e2d.odin.application.fake.MutableClock;
import com.e2d.odin.application.fake.People;
import com.e2d.odin.application.fake.SequenceIdGenerator;
import com.e2d.odin.application.fake.SequenceTokenGenerator;
import com.e2d.odin.application.identity.ResolveActor;
import com.e2d.odin.application.identity.StoredAdminSessions;
import com.e2d.odin.application.shared.SessionSettings;
import com.e2d.odin.domain.identity.AccessKey;
import com.e2d.odin.domain.identity.Membership;
import com.e2d.odin.domain.identity.Role;
import com.e2d.odin.domain.identity.User;
import com.e2d.odin.domain.shared.AccessKeyId;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.UserId;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Un Odín con OAuth encendido, en memoria, y trabajadores con su clave. */
final class OAuthFixture {

    static final String ISSUER = "https://odin.test";
    static final String RESOURCE = ISSUER + "/mcp";
    static final String CALLBACK = "https://claude.ai/api/mcp/auth_callback";
    static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    static final String CLIENT = "odin-client-a";

    record Worker(UserId id, CompanyId company, AccessKeyId keyId, String prefix, String plainKey) {
    }

    private static final AtomicInteger PREFIXES = new AtomicInteger(10_000_000);

    final InMemoryAccessKeyRepository keys = new InMemoryAccessKeyRepository();
    final InMemoryUserRepository users = new InMemoryUserRepository();
    final InMemoryMembershipRepository memberships = new InMemoryMembershipRepository();
    final InMemoryOAuthRepository oauth = new InMemoryOAuthRepository();
    final InMemoryAuditLog audit = new InMemoryAuditLog();
    final FakeSecretHasher secrets = new FakeSecretHasher();
    final MutableClock clock = new MutableClock();
    final SequenceTokenGenerator tokens = new SequenceTokenGenerator();
    final SequenceIdGenerator ids = new SequenceIdGenerator();
    final OAuthSettings settings = new OAuthSettings(Optional.of(ISSUER), List.of(CALLBACK), Duration.ofHours(1),
            Duration.ofDays(30));
    final ResolveActor actors = new ResolveActor(keys, users, memberships, new StoredAdminSessions(
            new InMemoryAdminSessionRepository(), secrets, tokens, new SessionSettings(Duration.ofHours(8)), clock),
            secrets);
    final TokenMinter minter = new TokenMinter(settings, oauth, secrets, tokens, ids, clock);
    final AuthorizeWithAccessKey authorize = new AuthorizeWithAccessKey(settings, actors, oauth, secrets, tokens, ids,
            clock, audit);
    final ResolveGrantActor resolveGrant = new ResolveGrantActor(oauth, keys, actors);
    final ExchangeAuthorizationCode exchange = new ExchangeAuthorizationCode(settings, oauth, secrets, minter,
            resolveGrant, ids, clock);
    final RefreshAccessToken refresh = new RefreshAccessToken(settings, oauth, secrets, minter, resolveGrant, clock);
    final IntrospectAccessToken introspect = new IntrospectAccessToken(settings, oauth, secrets, resolveGrant, clock);

    Worker givenWorker() {
        return givenWorker(new CompanyId(UUID.randomUUID()));
    }

    Worker givenWorker(CompanyId company) {
        UserId id = new UserId(UUID.randomUUID());
        users.save(new User(id, "Wanda", Optional.of("Pérez"), People.nextCode(), Optional.empty(), false, true,
                Optional.empty()));
        memberships.save(new Membership(id, company, Set.of(Role.WORKER), true));
        String prefix = String.valueOf(PREFIXES.incrementAndGet());
        String secret = "secreto-" + UUID.randomUUID();
        AccessKeyId keyId = new AccessKeyId(UUID.randomUUID());
        keys.save(new AccessKey(keyId, id, company, "portátil", prefix, secrets.hash(secret), clock.instant(),
                Optional.empty()));
        return new Worker(id, company, keyId, prefix, "odin_" + prefix + "_" + secret);
    }

    AuthorizationRequest request() {
        return new AuthorizationRequest("code", CLIENT, CALLBACK, CHALLENGE, "S256", Optional.of(RESOURCE));
    }

    String codeFor(Worker worker) {
        return authorize.execute(request(), worker.plainKey());
    }

    TokenPair tokensFor(Worker worker) {
        return exchange.execute(codeFor(worker), CLIENT, CALLBACK, VERIFIER, Optional.of(RESOURCE));
    }

    void revokeKey(Worker worker) {
        keys.save(keys.findById(worker.keyId()).orElseThrow().revoked(clock.instant()));
    }

    void deactivateMembership(Worker worker) {
        memberships.save(new Membership(worker.id(), worker.company(), Set.of(Role.WORKER), false));
    }
}
