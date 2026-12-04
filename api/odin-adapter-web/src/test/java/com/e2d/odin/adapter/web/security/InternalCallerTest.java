package com.e2d.odin.adapter.web.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class InternalCallerTest {

    private static MockHttpServletRequest withSecret(String secret) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(InternalCaller.SECRET_HEADER, secret);
        return request;
    }

    @Test
    void acceptsOnlyTheConfiguredSecret() {
        InternalCaller caller = new InternalCaller("secreto-interno");
        assertThat(caller.accepts(withSecret("secreto-interno"))).isTrue();
        assertThat(caller.accepts(withSecret("secreto-intern"))).isFalse();
        assertThat(caller.accepts(new MockHttpServletRequest())).isFalse();
    }

    @Test
    void emptyConfiguredSecretNeverMatches() {
        InternalCaller caller = new InternalCaller("  ");
        assertThat(caller.accepts(withSecret(""))).isFalse();
        assertThat(caller.accepts(withSecret("  "))).isFalse();
        assertThat(caller.accepts(new MockHttpServletRequest())).isFalse();
    }

    @Test
    void forwardedRequestIsNeverInternal() {
        MockHttpServletRequest request = withSecret("secreto-interno");
        request.addHeader("X-Forwarded-For", "10.0.0.1");
        assertThat(new InternalCaller("secreto-interno").accepts(request)).isFalse();
    }
}
