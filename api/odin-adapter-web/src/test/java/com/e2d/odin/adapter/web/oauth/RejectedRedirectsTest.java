package com.e2d.odin.adapter.web.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import com.e2d.odin.application.oauth.OAuthSettings;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class RejectedRedirectsTest {

    private static final String CLAUDE = "https://claude.ai/api/mcp/auth_callback";
    private static final OAuthSettings SETTINGS = new OAuthSettings(Optional.of("https://odin.test"),
            List.of(CLAUDE), Duration.ofHours(1), Duration.ofDays(30));

    @Test
    void dropsQueryAndFragmentAndKeepsOnlyRejected() {
        assertThat(RejectedRedirects.describe(List.of(CLAUDE, "https://chatgpt.com/c/abc?x=secreto#f"), SETTINGS))
                .containsExactly("https://chatgpt.com/c/abc");
    }

    @Test
    void nothingToReportWhenAllowedEmptyOrNull() {
        assertThat(RejectedRedirects.describe(List.of(CLAUDE), SETTINGS)).isEmpty();
        assertThat(RejectedRedirects.describe(List.of(), SETTINGS)).isEmpty();
        assertThat(RejectedRedirects.describe(null, SETTINGS)).isEmpty();
    }

    @Test
    void removesControlCharsTruncatesAndCaps() {
        assertThat(RejectedRedirects.describe(List.of("https://a.test/x\r\ny\u0007z"), SETTINGS))
                .containsExactly("https://a.test/xyz");
        assertThat(RejectedRedirects.describe(List.of("https://a.test/" + "p".repeat(500)), SETTINGS).get(0))
                .hasSize(200);
        List<String> many = IntStream.range(0, 10).mapToObj(i -> "https://a.test/" + i).toList();
        assertThat(RejectedRedirects.describe(many, SETTINGS)).hasSize(6);
    }

    @Test
    void unparsableIsMarked() {
        assertThat(RejectedRedirects.describe(List.of("ht tp://mal formada", "sin-esquema"), SETTINGS))
                .containsExactly("(no válida)", "(no válida)");
    }
}
