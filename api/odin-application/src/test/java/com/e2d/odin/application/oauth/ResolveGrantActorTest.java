package com.e2d.odin.application.oauth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.e2d.odin.domain.identity.Actor;
import com.e2d.odin.domain.identity.Role;
import com.e2d.odin.domain.shared.UnauthorizedException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ResolveGrantActorTest {

    private final OAuthFixture f = new OAuthFixture();

    private UUID grantOf(OAuthFixture.Worker worker) {
        return f.introspect.execute(f.tokensFor(worker).accessToken()).orElseThrow();
    }

    @Test
    void resolvesWorkerOfGrantKey() {
        OAuthFixture.Worker worker = f.givenWorker();
        Actor actor = f.resolveGrant.execute(grantOf(worker));
        assertThat(actor.userId()).isEqualTo(worker.id());
        assertThat(actor.role()).isEqualTo(Role.WORKER);
        assertThat(actor.companies()).containsExactly(worker.company());
    }

    @Test
    void revokedGrantIsUnauthorized() {
        UUID grant = grantOf(f.givenWorker());
        f.oauth.revokeGrant(grant, f.clock.instant());
        assertThatThrownBy(() -> f.resolveGrant.execute(grant)).isInstanceOf(UnauthorizedException.class);
        assertThatThrownBy(() -> f.resolveGrant.execute(UUID.randomUUID())).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void revokedKeyIsUnauthorized() {
        OAuthFixture.Worker worker = f.givenWorker();
        UUID grant = grantOf(worker);
        f.revokeKey(worker);
        assertThatThrownBy(() -> f.resolveGrant.execute(grant)).isInstanceOf(UnauthorizedException.class);
    }

    @Test
    void removedMembershipIsUnauthorized() {
        OAuthFixture.Worker worker = f.givenWorker();
        UUID grant = grantOf(worker);
        f.deactivateMembership(worker);
        assertThatThrownBy(() -> f.resolveGrant.execute(grant)).isInstanceOf(UnauthorizedException.class);
    }
}
