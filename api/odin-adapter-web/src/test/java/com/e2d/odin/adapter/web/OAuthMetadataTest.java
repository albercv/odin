package com.e2d.odin.adapter.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

class OAuthMetadataTest extends WebTestSupport {

    @Test
    void authorizationServerMetadataMatchesClaudeRequirements() throws Exception {
        mvc.perform(get("/.well-known/oauth-authorization-server")).andExpect(status().isOk())
                .andExpect(jsonPath("$.issuer").value("https://odin.test"))
                .andExpect(jsonPath("$.authorization_endpoint").value("https://odin.test/oauth/authorize"))
                .andExpect(jsonPath("$.token_endpoint").value("https://odin.test/oauth/token"))
                .andExpect(jsonPath("$.registration_endpoint").value("https://odin.test/oauth/register"))
                .andExpect(jsonPath("$.code_challenge_methods_supported[0]").value("S256"))
                .andExpect(jsonPath("$.code_challenge_methods_supported.length()").value(1))
                .andExpect(jsonPath("$.token_endpoint_auth_methods_supported[0]").value("none"))
                .andExpect(jsonPath("$.response_types_supported[0]").value("code"))
                .andExpect(jsonPath("$.grant_types_supported.length()").value(2))
                .andExpect(jsonPath("$.authorization_response_iss_parameter_supported").value(true))
                .andExpect(jsonPath("$.client_id_metadata_document_supported").doesNotExist());
    }

    @Test
    void protectedResourceMetadataAtRootAndPath() throws Exception {
        for (String path : new String[] {"/.well-known/oauth-protected-resource",
                "/.well-known/oauth-protected-resource/mcp"}) {
            mvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.resource").value("https://odin.test/mcp"))
                    .andExpect(jsonPath("$.authorization_servers[0]").value("https://odin.test"))
                    .andExpect(jsonPath("$.authorization_servers.length()").value(1))
                    .andExpect(jsonPath("$.bearer_methods_supported[0]").value("header"));
        }
    }
}
