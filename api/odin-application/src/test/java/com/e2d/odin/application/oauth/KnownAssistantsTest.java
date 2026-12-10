package com.e2d.odin.application.oauth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class KnownAssistantsTest {

    @Test
    void namesClaudeAndChatGpt() {
        assertThat(KnownAssistants.nameFor("https://claude.ai/api/mcp/auth_callback")).contains("Claude");
        assertThat(KnownAssistants.nameFor("https://chatgpt.com/connector_platform_oauth_redirect"))
                .contains("ChatGPT");
    }

    @Test
    void unknownNullAndNearMissesHaveNoName() {
        assertThat(KnownAssistants.nameFor(null)).isEqualTo(Optional.empty());
        assertThat(KnownAssistants.nameFor("https://ia.ejemplo.test/vuelta")).isEmpty();
        assertThat(KnownAssistants.nameFor("https://claude.ai/api/mcp/AUTH_CALLBACK")).isEmpty();
        assertThat(KnownAssistants.nameFor("https://claude.ai/api/mcp/auth_callback/")).isEmpty();
        assertThat(KnownAssistants.nameFor("https://chatgpt.com/connector_platform_oauth_redirect/")).isEmpty();
    }
}
