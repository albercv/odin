package com.e2d.odin.adapter.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import tools.jackson.databind.json.JsonMapper;

class InternalOAuthTest extends WebTestSupport {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private String accessToken() throws Exception {
        OAuthFlowWebTestSupport support = new OAuthFlowWebTestSupport();
        String code = support.code();
        String body = mvc.perform(post("/oauth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "authorization_code").param("code", code)
                .param("client_id", OAuthFlowWebTest.CLIENT).param("redirect_uri", TestWiring.CALLBACK)
                .param("code_verifier", OAuthFlowWebTest.VERIFIER)).andReturn().getResponse().getContentAsString();
        return (String) JSON.readValue(body, Map.class).get("access_token");
    }

    /** Reutiliza el flujo de la página para conseguir un código con una clave nueva. */
    private final class OAuthFlowWebTestSupport {
        String code() throws Exception {
            String key = workerKey(newCompany()).substring("Bearer ".length());
            String location = mvc.perform(OAuthFlowWebTest.withParams(post("/oauth/authorize"),
                    OAuthFlowWebTest.with(OAuthFlowWebTest.authorizeParams(), "access_key", key)))
                    .andReturn().getResponse().getHeader("Location");
            return OAuthFlowWebTest.query(location).get("code");
        }
    }

    private String grantId() throws Exception {
        String body = mvc.perform(introspect(accessToken()).header("X-Odin-Internal", INTERNAL))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true))
                .andReturn().getResponse().getContentAsString();
        return (String) JSON.readValue(body, Map.class).get("grantId");
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder introspect(String token) {
        return post("/internal/oauth/introspect").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\"}");
    }

    @Test
    void introspectWithSecretGivesGrant() throws Exception {
        grantId();
        mvc.perform(introspect("odin-at_desconocido").header("X-Odin-Internal", INTERNAL))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.grantId").doesNotExist());
    }

    @Test
    void introspectWithoutSecretIs401() throws Exception {
        String token = accessToken();
        mvc.perform(introspect(token)).andExpect(status().isUnauthorized());
        mvc.perform(introspect(token).header("X-Odin-Internal", "otro")).andExpect(status().isUnauthorized());
    }

    @Test
    void introspectWithForwardedForIs401() throws Exception {
        mvc.perform(introspect(accessToken()).header("X-Odin-Internal", INTERNAL).header("X-Forwarded-For", "1.2.3.4"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void workerRouteWithGrantActsAsWorker() throws Exception {
        mvc.perform(get("/v1/me").header("X-Odin-Internal", INTERNAL).header("X-Odin-Grant", grantId()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.kind").value("WORKER"));
    }

    @Test
    void grantHeaderWithoutSecretIs401() throws Exception {
        String grant = grantId();
        mvc.perform(get("/v1/me").header("X-Odin-Grant", grant)).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/me").header("X-Odin-Grant", grant).header("X-Odin-Internal", INTERNAL)
                .header("X-Forwarded-For", "1.2.3.4")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/me").header("X-Odin-Grant", "no-es-uuid").header("X-Odin-Internal", INTERNAL))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void accessTokenIsRejectedOnWorkerRoutes() throws Exception {
        mvc.perform(get("/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken()))
                .andExpect(status().isUnauthorized());
    }
}
