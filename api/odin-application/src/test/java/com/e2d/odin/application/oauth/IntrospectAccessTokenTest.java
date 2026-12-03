package com.e2d.odin.application.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import com.e2d.odin.domain.identity.User;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class IntrospectAccessTokenTest {

    private final OAuthFixture f = new OAuthFixture();

    @Test
    void activeAccessTokenGivesGrantId() {
        TokenPair pair = f.tokensFor(f.givenWorker());
        assertThat(f.introspect.execute(pair.accessToken())).isPresent();
        f.clock.advance(Duration.ofMinutes(59));
        assertThat(f.introspect.execute(pair.accessToken())).isPresent();
    }

    @Test
    void expiredAccessTokenIsEmpty() {
        TokenPair pair = f.tokensFor(f.givenWorker());
        f.clock.advance(Duration.ofHours(1).plusSeconds(1));
        assertThat(f.introspect.execute(pair.accessToken())).isEmpty();
    }

    @Test
    void refreshTokenIsEmpty() {
        assertThat(f.introspect.execute(f.tokensFor(f.givenWorker()).refreshToken())).isEmpty();
    }

    @Test
    void revokedKeyIsEmpty() {
        OAuthFixture.Worker worker = f.givenWorker();
        TokenPair pair = f.tokensFor(worker);
        f.revokeKey(worker);
        assertThat(f.introspect.execute(pair.accessToken())).isEmpty();
    }

    @Test
    void deactivatedPersonIsEmpty() {
        OAuthFixture.Worker worker = f.givenWorker();
        TokenPair pair = f.tokensFor(worker);
        User user = f.users.findById(worker.id()).orElseThrow();
        f.users.save(new User(user.id(), user.firstName(), user.lastName(), user.personCode(), user.email(),
                user.groupAdmin(), false, user.passwordHash()));
        assertThat(f.introspect.execute(pair.accessToken())).isEmpty();
    }

    @Test
    void unknownOrMalformedIsEmpty() {
        OAuthFixture.Worker worker = f.givenWorker();
        assertThat(f.introspect.execute(worker.plainKey())).isEmpty();
        assertThat(f.introspect.execute("odin-at_desconocido")).isEmpty();
        assertThat(f.introspect.execute("")).isEmpty();
        assertThat(f.introspect.execute(null)).isEmpty();
    }
}
