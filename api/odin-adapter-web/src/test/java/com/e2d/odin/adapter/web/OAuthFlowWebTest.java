package com.e2d.odin.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

@ExtendWith(OutputCaptureExtension.class)
class OAuthFlowWebTest extends WebTestSupport {

    static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    static final String CLIENT = "odin-client-web";

    static Map<String, String> authorizeParams() {
        return Map.of("response_type", "code", "client_id", CLIENT, "redirect_uri", TestWiring.CALLBACK,
                "code_challenge", CHALLENGE, "code_challenge_method", "S256", "state", "estado-1",
                "resource", "https://odin.test/mcp");
    }

    static MockHttpServletRequestBuilder withParams(MockHttpServletRequestBuilder builder, Map<String, String> params) {
        params.forEach(builder::param);
        return builder;
    }

    static Map<String, String> with(Map<String, String> params, String key, String value) {
        Map<String, String> copy = new java.util.HashMap<>(params);
        copy.put(key, value);
        return copy;
    }

    /** El valor de la clave sin «Bearer ». */
    String plainKey() {
        return workerKey(newCompany()).substring("Bearer ".length());
    }

    String codeFor(String plainKey) throws Exception {
        String location = mvc.perform(withParams(post("/oauth/authorize"), with(authorizeParams(), "access_key",
                plainKey))).andExpect(status().isSeeOther()).andReturn().getResponse().getHeader("Location");
        return query(location).get("code");
    }

    static Map<String, String> query(String location) {
        return UriComponentsBuilder.fromUri(URI.create(location)).build().getQueryParams().toSingleValueMap()
                .entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                        e -> java.net.URLDecoder.decode(e.getValue(), java.nio.charset.StandardCharsets.UTF_8)));
    }

    @Test
    void registerReturns201WithClientId() throws Exception {
        mvc.perform(post("/oauth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"redirect_uris\":[\"" + TestWiring.CALLBACK + "\"],\"client_name\":\"Claude\","
                        + "\"token_endpoint_auth_method\":\"none\",\"grant_types\":[\"authorization_code\","
                        + "\"refresh_token\"]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.client_id").value(org.hamcrest.Matchers.startsWith("odin-client-")))
                .andExpect(jsonPath("$.redirect_uris[0]").value(TestWiring.CALLBACK))
                .andExpect(jsonPath("$.token_endpoint_auth_method").value("none"));
    }

    @Test
    void registerRejectsForeignRedirect() throws Exception {
        mvc.perform(post("/oauth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"redirect_uris\":[\"https://evil.test/cb\"]}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_redirect_uri"));
    }

    @Test
    void authorizePageNamesTheAiAndEscapesState() throws Exception {
        mvc.perform(withParams(get("/oauth/authorize"), with(authorizeParams(), "state", "\"><script>x</script>")))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andExpect(content().string(containsString("Vas a conectar Odín con <strong>Claude</strong>")))
                .andExpect(content().string(containsString("name=\"access_key\"")))
                .andExpect(content().string(not(containsString("<script>x"))))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string("Content-Security-Policy",
                        containsString("form-action 'self' https://claude.ai")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")));
    }

    @Test
    void registerLogsForeignRedirectWithoutQuery(CapturedOutput output) throws Exception {
        mvc.perform(post("/oauth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"redirect_uris\":[\"https://chatgpt.com/connector/oauth/abc123?x=secreto\"]}"))
                .andExpect(status().isBadRequest());
        assertThat(output).contains("dirección de vuelta no permitida en registro")
                .contains("https://chatgpt.com/connector/oauth/abc123").doesNotContain("secreto");
    }

    @Test
    void registerWithAllowedRedirectLogsNothing(CapturedOutput output) throws Exception {
        mvc.perform(post("/oauth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"redirect_uris\":[\"" + TestWiring.CALLBACK + "\"]}")).andExpect(status().isCreated());
        assertThat(output).doesNotContain("dirección de vuelta no permitida");
    }

    @Test
    void authorizeLogsForeignRedirectWithoutSecrets(CapturedOutput output) throws Exception {
        mvc.perform(withParams(post("/oauth/authorize"), with(with(with(authorizeParams(), "redirect_uri",
                "https://ia.ejemplo.test/vuelta?code=c0d1go"), "state", "estado-secreto"), "access_key",
                "odin_clave-ficticia"))).andExpect(status().isBadRequest());
        assertThat(output).contains("dirección de vuelta no permitida en autorización")
                .contains("https://ia.ejemplo.test/vuelta").doesNotContain("estado-secreto")
                .doesNotContain("odin_clave-ficticia").doesNotContain("c0d1go");
    }

    @Test
    void authorizeWithAllowedRedirectAndBlankClientLogsNothing(CapturedOutput output) throws Exception {
        mvc.perform(withParams(get("/oauth/authorize"), with(authorizeParams(), "client_id", "")));
        assertThat(output).doesNotContain("dirección de vuelta no permitida");
    }

    @Test
    void authorizeWithForeignRedirectShowsErrorWithoutRedirect() throws Exception {
        mvc.perform(withParams(get("/oauth/authorize"), with(authorizeParams(), "redirect_uri", "https://evil.test/cb")))
                .andExpect(status().isBadRequest()).andExpect(header().doesNotExist("Location"))
                .andExpect(content().string(not(containsString("evil.test"))));
    }

    @Test
    void authorizeWithPlainMethodRedirectsWithError() throws Exception {
        String location = mvc.perform(withParams(get("/oauth/authorize"),
                with(authorizeParams(), "code_challenge_method", "plain"))).andExpect(status().isSeeOther())
                .andReturn().getResponse().getHeader("Location");
        assertThat(location).startsWith(TestWiring.CALLBACK + "?");
        assertThat(query(location)).containsEntry("error", "invalid_request").containsEntry("state", "estado-1")
                .containsEntry("iss", "https://odin.test");
    }

    @Test
    void wrongKeyRerendersFormWith401() throws Exception {
        mvc.perform(withParams(post("/oauth/authorize"), with(authorizeParams(), "access_key", "odin_12345678_mala")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().string(containsString("name=\"access_key\"")))
                .andExpect(content().string(containsString("no es válida")))
                .andExpect(content().string(not(containsString("odin_12345678_mala"))));
    }

    @Test
    void sixthFailureForSameKeyIs429() throws Exception {
        Map<String, String> params = with(authorizeParams(), "access_key", "odin_87654321_mala");
        for (int i = 0; i < 5; i++) {
            mvc.perform(withParams(post("/oauth/authorize"), params)).andExpect(status().isUnauthorized());
        }
        mvc.perform(withParams(post("/oauth/authorize"), params)).andExpect(status().isTooManyRequests())
                .andExpect(content().string(containsString("Demasiados intentos")));
    }

    @Test
    void validKeyRedirects303WithCodeStateAndIss() throws Exception {
        String location = mvc.perform(withParams(post("/oauth/authorize"), with(authorizeParams(), "access_key",
                plainKey()))).andExpect(status().isSeeOther()).andReturn().getResponse().getHeader("Location");
        assertThat(location).startsWith(TestWiring.CALLBACK + "?");
        assertThat(query(location).get("code")).startsWith("odin-code_");
        assertThat(query(location)).containsEntry("state", "estado-1").containsEntry("iss", "https://odin.test");
    }

    @Test
    void tokenEndpointAcceptsFormAndReturnsNoStore() throws Exception {
        String code = codeFor(plainKey());
        mvc.perform(post("/oauth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "authorization_code").param("code", code).param("client_id", CLIENT)
                .param("redirect_uri", TestWiring.CALLBACK).param("code_verifier", VERIFIER)
                .param("resource", "https://odin.test/mcp"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.token_type").value("Bearer"))
                .andExpect(jsonPath("$.expires_in").value(3600))
                .andExpect(jsonPath("$.access_token").value(org.hamcrest.Matchers.startsWith("odin-at_")))
                .andExpect(jsonPath("$.refresh_token").value(org.hamcrest.Matchers.startsWith("odin-rt_")));
    }

    @Test
    void tokenErrorsAreRfc6749Json() throws Exception {
        mvc.perform(post("/oauth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "authorization_code").param("code", "odin-code_nope").param("client_id", CLIENT)
                .param("redirect_uri", TestWiring.CALLBACK).param("code_verifier", VERIFIER))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("invalid_grant"));
        mvc.perform(post("/oauth/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .param("grant_type", "password")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("unsupported_grant_type"));
    }

    @Test
    void tokenRejectsJsonBody() throws Exception {
        mvc.perform(post("/oauth/token").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType());
    }
}
