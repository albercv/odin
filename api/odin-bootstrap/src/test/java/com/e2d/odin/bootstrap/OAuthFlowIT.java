package com.e2d.odin.bootstrap;

import static com.e2d.odin.bootstrap.ApiClient.map;
import static org.assertj.core.api.Assertions.assertThat;

import com.e2d.odin.bootstrap.ApiClient.Reply;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** El conector entero contra Postgres: alta, entrada con la clave, canje, renovación, aislamiento y retirada. */
@SpringBootTest(classes = OdinApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT)
class OAuthFlowIT {

    private static final String SETUP_TOKEN = "setup-oauth-token";
    private static final String ISSUER = "https://odin.test";
    private static final String CALLBACK = "https://claude.ai/api/mcp/auth_callback";
    private static final String INTERNAL = "secreto-interno-de-prueba";
    private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    private static final String ADMIN_EMAIL = "admin@ejemplo.test";
    private static final String ADMIN_PASSWORD = "clave-muy-larga-1";
    // base de datos propia: la instalación (setup) solo se hace una vez
    private static final java.util.concurrent.atomic.AtomicInteger COMPANIES = new java.util.concurrent.atomic.AtomicInteger();
    private static final PostgreSQLContainer PG = new PostgreSQLContainer("postgres:17.10");

    static {
        PG.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("ODIN_DB_URL", PG::getJdbcUrl);
        registry.add("ODIN_DB_OWNER_USER", PG::getUsername);
        registry.add("ODIN_DB_OWNER_PASSWORD", PG::getPassword);
        registry.add("ODIN_DB_APP_USER", () -> "odin_app");
        registry.add("ODIN_DB_APP_PASSWORD", () -> "app-test-password");
        registry.add("ODIN_SETUP_TOKEN", () -> SETUP_TOKEN);
        registry.add("ODIN_ORIGINALS_DIR", () -> System.getProperty("java.io.tmpdir"));
        registry.add("ODIN_UPLOAD_MAX_BYTES", () -> "1000000");
        registry.add("ODIN_OAUTH_ISSUER", () -> ISSUER);
        registry.add("ODIN_MCP_INTERNAL_TOKEN", () -> INTERNAL);
    }

    @LocalServerPort int port;

    private ApiClient api;
    private JdbcClient owner;
    private String adminCookie;
    private String company;

    private record Worker(String userId, String keyId, String plainKey) {
    }

    @BeforeEach
    void setUp() {
        api = new ApiClient(port);
        owner = JdbcClient.create(new DriverManagerDataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword()));
        owner.sql("UPDATE audit_setting SET enabled = true, usage_policy_reference = 'https://politica.test'")
                .update();
        Reply setup = api.post("/v1/setup", map("setupToken", SETUP_TOKEN, "groupName", "Grupo Ejemplo", "adminName",
                "Admin", "adminEmail", ADMIN_EMAIL, "password", ADMIN_PASSWORD));
        assertThat(setup.status()).isIn(201, 409);
        adminCookie = api.post("/v1/admin/session", map("email", ADMIN_EMAIL, "password", ADMIN_PASSWORD))
                .setCookie().split(";")[0];
        String code = "OA%04d".formatted(COMPANIES.incrementAndGet());
        company = api.post("/v1/admin/companies", map("name", "Ejemplo " + code, "code", code), "Cookie",
                adminCookie).json().get("id").asString();
        assertThat(api.put("/v1/admin/companies/" + company + "/capabilities",
                map("capabilities", List.of("SEARCH_KNOWLEDGE")), "Cookie", adminCookie).status()).isEqualTo(200);
    }

    @Test
    void workerConnectsRefreshesAndKeyRevocationEndsAccess() {
        Worker marta = worker("marta", List.of(project("Comunidad Pinar")));
        String client = register();
        Map<String, String> first = tokens(client, codeFor(client, marta));
        String grant = introspect(first.get("access_token"));
        assertThat(asWorker(grant).status()).isEqualTo(200);
        assertThat(owner.sql("""
                SELECT count(*) FROM audit_event WHERE action = 'OAUTH_CONNECTED' AND outcome = 'DONE'
                   AND actor_user_id = CAST(:user AS uuid) AND details ->> 'prefix' = :prefix
                   AND details ->> 'redirectHost' = 'claude.ai'""").param("user", marta.userId())
                .param("prefix", marta.plainKey().substring(5, 13)).query(Long.class).single()).isEqualTo(1);

        Map<String, String> second = refresh(client, first.get("refresh_token"));
        assertThat(introspect(second.get("access_token"))).isEqualTo(grant);
        Reply reuse = api.form("/oauth/token", Map.of("grant_type", "refresh_token", "client_id", client,
                "refresh_token", first.get("refresh_token")));
        assertThat(reuse.status()).isEqualTo(400);
        assertThat(reuse.json().get("error").asString()).isEqualTo("invalid_grant");
        assertThat(isActive(second.get("access_token"))).isFalse();
        assertThat(asWorker(grant).status()).isEqualTo(401);

        Map<String, String> again = tokens(client, codeFor(client, marta));
        String newGrant = introspect(again.get("access_token"));
        assertThat(api.delete("/v1/admin/keys/" + marta.keyId(), "Cookie", adminCookie).status()).isEqualTo(204);
        assertThat(isActive(again.get("access_token"))).isFalse();
        assertThat(asWorker(newGrant).status()).isEqualTo(401);
        assertThat(api.form("/oauth/token", Map.of("grant_type", "refresh_token", "client_id", client,
                "refresh_token", again.get("refresh_token"))).status()).isEqualTo(400);
    }

    @Test
    void defaultConfigurationConnectsClaudeAndChatGptOnly() {
        // Claude y ChatGPT, activadas por defecto (D-140, D-141); cualquier otra vuelta, fuera.
        assertThat(registerWith(CALLBACK).status()).isEqualTo(201);
        assertThat(registerWith("https://chatgpt.com/connector_platform_oauth_redirect").status()).isEqualTo(201);
        for (String foreign : List.of("https://evil.example/cb", "https://chatgpt.com/connector/oauth/prueba")) {
            Reply rejected = registerWith(foreign);
            assertThat(rejected.status()).isEqualTo(400);
            assertThat(rejected.json().get("error").asString()).isEqualTo("invalid_redirect_uri");
        }
    }

    private Reply registerWith(String redirectUri) {
        return api.post("/oauth/register", map("redirect_uris", List.of(redirectUri)));
    }

    @Test
    void eachGrantSeesOnlyItsProjects() {
        String pinar = project("Comunidad Pinar");
        String robles = project("Comunidad Robles");
        String client = register();
        String marta = introspect(tokens(client, codeFor(client, worker("marta", List.of(pinar))))
                .get("access_token"));
        String javier = introspect(tokens(client, codeFor(client, worker("javier", List.of(robles))))
                .get("access_token"));
        assertThat(projectsOf(marta)).containsExactly(pinar);
        assertThat(projectsOf(javier)).containsExactly(robles);
    }

    @Test
    void internalRouteRejectsForwardedOrUnsignedCalls() {
        String client = register();
        String token = tokens(client, codeFor(client, worker("ana", List.of()))).get("access_token");
        assertThat(api.post("/internal/oauth/introspect", map("token", token)).status()).isEqualTo(401);
        assertThat(api.post("/internal/oauth/introspect", map("token", token), "X-Odin-Internal", INTERNAL,
                "X-Forwarded-For", "203.0.113.7").status()).isEqualTo(401);
        assertThat(api.get("/v1/me", "Authorization", "Bearer " + token).status()).isEqualTo(401);
    }

    private String project(String name) {
        return api.post("/v1/admin/companies/" + company + "/projects", map("name", name), "Cookie", adminCookie)
                .json().get("id").asString();
    }

    private Worker worker(String name, List<String> projects) {
        Reply added = api.post("/v1/admin/companies/" + company + "/members", map("firstName", name, "lastName",
                "Ejemplo", "email", name + System.nanoTime() + "@ejemplo.test", "roles", List.of("WORKER"),
                "projectIds", projects), "Cookie", adminCookie);
        assertThat(added.status()).isEqualTo(201);
        String userId = added.json().get("member").get("userId").asString();
        Reply key = api.post("/v1/admin/companies/" + company + "/members/" + userId + "/keys",
                map("label", "conector"), "Cookie", adminCookie);
        return new Worker(userId, key.json().get("id").asString(), key.json().get("key").asString());
    }

    private String register() {
        Reply registered = api.post("/oauth/register", map("redirect_uris", List.of(CALLBACK), "client_name",
                "Claude", "token_endpoint_auth_method", "none"));
        assertThat(registered.status()).isEqualTo(201);
        return registered.json().get("client_id").asString();
    }

    private Map<String, String> authorizeParams(String client) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("response_type", "code");
        params.put("client_id", client);
        params.put("redirect_uri", CALLBACK);
        params.put("code_challenge", CHALLENGE);
        params.put("code_challenge_method", "S256");
        params.put("state", "estado-" + client);
        params.put("resource", ISSUER + "/mcp");
        return params;
    }

    private String codeFor(String client, Worker worker) {
        Map<String, String> params = authorizeParams(client);
        String query = params.entrySet().stream().map(e -> e.getKey() + "=" + encode(e.getValue()))
                .collect(Collectors.joining("&"));
        Reply page = api.get("/oauth/authorize?" + query);
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.body()).contains("claude.ai");
        params.put("access_key", worker.plainKey());
        Reply submitted = api.form("/oauth/authorize", params);
        assertThat(submitted.status()).isEqualTo(303);
        Map<String, String> back = query(submitted.header("Location"));
        assertThat(back).containsEntry("state", "estado-" + client).containsEntry("iss", ISSUER);
        return back.get("code");
    }

    private Map<String, String> tokens(String client, String code) {
        Reply reply = api.form("/oauth/token", Map.of("grant_type", "authorization_code", "code", code,
                "client_id", client, "redirect_uri", CALLBACK, "code_verifier", VERIFIER, "resource",
                ISSUER + "/mcp"));
        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.header("Cache-Control")).contains("no-store");
        return Map.of("access_token", reply.json().get("access_token").asString(), "refresh_token",
                reply.json().get("refresh_token").asString());
    }

    private Map<String, String> refresh(String client, String refreshToken) {
        Reply reply = api.form("/oauth/token", Map.of("grant_type", "refresh_token", "client_id", client,
                "refresh_token", refreshToken));
        assertThat(reply.status()).isEqualTo(200);
        return Map.of("access_token", reply.json().get("access_token").asString(), "refresh_token",
                reply.json().get("refresh_token").asString());
    }

    private boolean isActive(String accessToken) {
        Reply reply = api.post("/internal/oauth/introspect", map("token", accessToken), "X-Odin-Internal", INTERNAL);
        assertThat(reply.status()).isEqualTo(200);
        return reply.json().get("active").asBoolean();
    }

    private String introspect(String accessToken) {
        assertThat(isActive(accessToken)).isTrue();
        return api.post("/internal/oauth/introspect", map("token", accessToken), "X-Odin-Internal", INTERNAL)
                .json().get("grantId").asString();
    }

    private Reply asWorker(String grant) {
        return api.get("/v1/me", "X-Odin-Internal", INTERNAL, "X-Odin-Grant", grant);
    }

    private List<String> projectsOf(String grant) {
        Reply me = asWorker(grant);
        assertThat(me.status()).isEqualTo(200);
        return StreamSupport.stream(me.json().get("projects").spliterator(), false)
                .map(p -> p.get("id").asString()).toList();
    }

    private static String encode(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static Map<String, String> query(String location) {
        return Arrays.stream(URI.create(location).getRawQuery().split("&")).map(p -> p.split("=", 2))
                .collect(Collectors.toMap(p -> p[0], p -> URLDecoder.decode(p[1], StandardCharsets.UTF_8)));
    }
}
