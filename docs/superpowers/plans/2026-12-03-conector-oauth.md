# Conector remoto con OAuth 2.1 · plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que un trabajador conecte Odín en Claude con la URL `/mcp`, pegue una vez su clave en una página de Odín y use las herramientas como él mismo.

**Architecture:** la API (Java, hexagonal) es el servidor de autorización: dominio `oauth`, casos de uso en `application.oauth`, repositorio Postgres y controladores web fuera de `/v1`. El MCP (`mcp-http`) es el servidor de recursos: consulta cada token por la ruta interna y llama a la API con el id de la autorización y un secreto interno. El nginx del panel sirve un único origen con `/mcp`, `/.well-known/oauth-*` y `/oauth/`.

**Tech Stack:** Java 21 + Spring Boot (API), Postgres 17 + Flyway, TypeScript + `@modelcontextprotocol/sdk` 1.32.2 (MCP), nginx, Docker Compose.

**Spec:** `docs/superpowers/specs/2026-12-03-conector-oauth-design.md`

## Global Constraints

- Sin cabeceras fijas ni claves en la URL; el HTTP del MCP no acepta claves `odin_`.
- OAuth apagado si `ODIN_OAUTH_ISSUER` está vacío: rutas OAuth e internas dan 404 y `/mcp` responde 401 sin `WWW-Authenticate`.
- Recurso: `<emisor>/mcp`. Vuelta por defecto: `https://claude.ai/api/mcp/auth_callback`.
- Tokens `odin-at_`, `odin-rt_`, `odin-code_` + `TokenGenerator.randomToken(32)`, guardados como `SecretHasher.hash(token completo)`.
- Duraciones: acceso `PT1H`, refresco `P30D`, código `PT5M`.
- Métodos de 30 líneas como máximo, nombres en inglés y camelCase, comentarios mínimos, textos al usuario en español.
- Migración `V35__oauth.sql` (comprobar antes del PR que sigue libre en `origin/feature/primera-carga-panel` y `origin/feature/prueba-cliente`).
- Los controladores OAuth e internos llevan `@Hidden`: no cambian `openapi.json` (los describen los metadatos RFC 8414 y RFC 9728).
- Sin atribución a Claude en commits ni PR. Cada tarea en `task/conector-oauth/<tarea>`, PR a `feature/conector-oauth`.

## Review Focus

1. **Refresco concurrente:** dos refrescos con el mismo token a la vez; solo uno gana (`markTokenUsed` atómico) y el otro recibe `invalid_grant` y anula la autorización. Prueba en la tarea 3 (`concurrentRotationLetsOnlyOneWin`).
2. **Doble canje del código:** el segundo canje da `invalid_grant` y anula la autorización nacida del primero. Prueba en la tarea 2.
3. **Secreto interno vacío:** con `ODIN_MCP_INTERNAL_TOKEN` vacío, una cabecera vacía no coincide. Prueba en la tarea 4.
4. **Parámetros con caracteres HTML en la página** (`state` con `"><script>`): se escapan. Prueba en la tarea 4.
5. **Token de otra autorización en una sesión MCP abierta:** `404`, nunca la sesión ajena. Prueba en la tarea 6.

---

### Task 1: Dominio, ajustes, registro y autorización con la clave

**Files:**
- Create: `api/odin-domain/src/main/java/com/e2d/odin/domain/oauth/{AuthorizationCode,OAuthGrant,OAuthToken,TokenKind,Pkce}.java`
- Create: `api/odin-application/src/main/java/com/e2d/odin/application/oauth/{OAuthSettings,OAuthError,OAuthTokens,AuthorizationRequest,RegisterClient,RegisteredClient,AuthorizeWithAccessKey}.java`
- Create: `api/odin-application/src/main/java/com/e2d/odin/application/port/OAuthRepository.java`
- Modify: `api/odin-application/src/main/java/com/e2d/odin/application/identity/ResolveActor.java` (hacer pública la búsqueda de la clave)
- Modify: `api/odin-domain/src/main/java/com/e2d/odin/domain/audit/AuditAction.java` (`OAUTH_CONNECTED`)
- Test: `api/odin-domain/src/test/java/com/e2d/odin/domain/oauth/PkceTest.java`, `api/odin-application/src/test/java/com/e2d/odin/application/oauth/{RegisterClientTest,AuthorizeWithAccessKeyTest}.java`, fake `api/odin-application/src/test/java/com/e2d/odin/application/fake/InMemoryOAuthRepository.java`

**Interfaces:**
- Produces:
  - `record AuthorizationCode(UUID id, String codeHash, AccessKeyId accessKeyId, String clientId, String redirectUri, String codeChallenge, String resource, Instant expiresAt, Optional<Instant> usedAt, Optional<UUID> grantId)`
  - `record OAuthGrant(UUID id, AccessKeyId accessKeyId, String clientId, String resource, Instant createdAt, Optional<Instant> revokedAt)` con `boolean active()`
  - `record OAuthToken(UUID id, UUID grantId, TokenKind kind, String tokenHash, Instant expiresAt, Optional<Instant> usedAt)` con `boolean usableAt(Instant now)`
  - `enum TokenKind { ACCESS, REFRESH }`
  - `final class Pkce { static boolean matches(String verifier, String challenge) }` (S256; el verificador 43–128 caracteres de `[A-Za-z0-9-._~]`)
  - `record OAuthSettings(Optional<String> issuer, List<String> redirectUris, Duration accessTtl, Duration refreshTtl)` con `boolean enabled()`, `String issuer()` (lanza `NotFoundException` si está apagado), `String resource()`, `boolean allowsRedirect(String uri)`
  - `class OAuthError extends RuntimeException` con `String error()` y `String description()`
  - `final class OAuthTokens` con `static final String ACCESS = "odin-at_", REFRESH = "odin-rt_", CODE = "odin-code_"` y `static String newToken(String start, TokenGenerator tokens)`
  - `record AuthorizationRequest(String responseType, String clientId, String redirectUri, String codeChallenge, String codeChallengeMethod, Optional<String> resource)`
  - `interface OAuthRepository { void saveCode(AuthorizationCode); Optional<AuthorizationCode> findCode(String codeHash); boolean markCodeUsed(UUID codeId, UUID grantId, Instant at); void saveGrant(OAuthGrant); Optional<OAuthGrant> findGrant(UUID id); void revokeGrant(UUID id, Instant at); void saveToken(OAuthToken); Optional<OAuthToken> findToken(String tokenHash); boolean markTokenUsed(UUID tokenId, Instant at); }` (`markXUsed` solo cambia si no estaba usado y devuelve si lo cambió)
  - `RegisterClient.execute(List<String> redirectUris, Optional<String> authMethod) → RegisteredClient(String clientId, List<String> redirectUris)`; `clientId = "odin-client-" + tokens.randomToken(16)`
  - `AuthorizeWithAccessKey.checkRedirect(AuthorizationRequest)` (lanza `OAuthError("invalid_request")`: página de error, sin redirigir), `checkRequest(AuthorizationRequest)` (errores que vuelven al cliente), `String execute(AuthorizationRequest, String plainKey)` → código `odin-code_…`
  - `ResolveActor.accessKey(String plainKey) → AccessKey` (la actual `findKey`, pública)

- [ ] **Step 1: pruebas que fallan**
  - `PkceTest`: `matchesRfc7636Example` (verificador `dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk`, reto `E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM` → `true`); `rejectsWrongVerifier`; `rejectsVerifierShorterThan43OrWithInvalidCharacters`.
  - `RegisterClientTest`: `registersAllowedRedirect` (devuelve `odin-client-…` y las mismas vueltas); `rejectsRedirectNotInAllowlist` (`invalid_redirect_uri`); `rejectsEmptyRedirects` (`invalid_redirect_uri`); `rejectsClientSecretAuthMethod` (`client_secret_post` → `invalid_client_metadata`); `rejectsWhenOAuthIsOff` (`NotFoundException`).
  - `AuthorizeWithAccessKeyTest`: `issuesSingleUseCodeBoundToClientRedirectChallengeAndResource`; `redirectNotAllowedIsPageError`; `missingClientIdIsPageError`; `plainChallengeMethodIsInvalidRequest`; `missingChallengeIsInvalidRequest`; `otherResourceIsInvalidTarget`; `absentResourceDefaultsToServerResource`; `revokedKeyIsUnauthorized`; `inactiveMembershipIsUnauthorized`; `recordsOauthConnectedWithKeyPrefix` (`InMemoryAuditLog`, acción `OAUTH_CONNECTED`, detalle `prefix`); `codeExpiresAfterFiveMinutes`.
  - `OAuthSettingsTest`: `allowsOnlyExactRedirect` (con barra final o mayúsculas en la ruta no vale); `resourceIsIssuerPlusMcp`; `offWhenIssuerEmpty`.
- [ ] **Step 2:** `cd api && mvn -q -pl odin-domain,odin-application -am test -Dtest='PkceTest,RegisterClientTest,AuthorizeWithAccessKeyTest,OAuthSettingsTest' -Dsurefire.failIfNoSpecifiedTests=false` → falla por compilación.
- [ ] **Step 3:** implementar los tipos de *Interfaces*. `OAuthSettings` solo admite vueltas `https://` o `http://` a `localhost`, `127.0.0.1` o `[::1]` (las demás se descartan al construir). `AuthorizeWithAccessKey` usa `ResolveActor.accessKey` y `ResolveActor.worker` y guarda el código con `SecretHasher.hash`.
- [ ] **Step 4:** el mismo comando pasa. `mvn -q -pl odin-application -am test` en verde (no rompe `ResolveActorTest`).
- [ ] **Step 5:** commit `feat: autorización OAuth con la clave personal (dominio y casos de uso)`.

### Task 2: Canje del código, refresco con rotación, consulta del token y la persona de una autorización

**Files:**
- Create: `api/odin-application/src/main/java/com/e2d/odin/application/oauth/{TokenPair,TokenMinter,ExchangeAuthorizationCode,RefreshAccessToken,IntrospectAccessToken,ResolveGrantActor}.java`
- Test: `api/odin-application/src/test/java/com/e2d/odin/application/oauth/{ExchangeAuthorizationCodeTest,RefreshAccessTokenTest,IntrospectAccessTokenTest,ResolveGrantActorTest}.java`

**Interfaces:**
- Consumes: tarea 1.
- Produces:
  - `record TokenPair(String accessToken, String refreshToken, long expiresInSeconds)`
  - `ExchangeAuthorizationCode.execute(String code, String clientId, String redirectUri, String codeVerifier, Optional<String> resource) → TokenPair`
  - `RefreshAccessToken.execute(String refreshToken, String clientId, Optional<String> resource) → TokenPair`
  - `IntrospectAccessToken.execute(String accessToken) → Optional<UUID>` (id de la autorización)
  - `ResolveGrantActor.execute(UUID grantId) → Actor` (lanza `UnauthorizedException`)
  - Errores con `OAuthError`: `invalid_grant`, `invalid_target`, `invalid_request`.

- [ ] **Step 1: pruebas que fallan**
  - Canje: `exchangesCodeForAccessAndRefresh` (formatos `odin-at_`/`odin-rt_`, `expiresInSeconds == 3600`); `codeIsSingleUseAndSecondExchangeRevokesGrant`; `wrongVerifierIsInvalidGrant`; `wrongClientIdIsInvalidGrant`; `wrongRedirectIsInvalidGrant`; `expiredCodeIsInvalidGrant`; `otherResourceIsInvalidTarget`; `revokedKeyBeforeExchangeIsInvalidGrant`.
  - Refresco: `rotatesRefreshAndIssuesNewAccess`; `reusingRotatedRefreshIsInvalidGrantAndRevokesGrant` (después, el acceso nuevo tampoco vale en la consulta); `expiredRefreshIsInvalidGrant` (tras 30 días + 1 s); `refreshOfOtherClientIsInvalidGrant`; `revokedKeyMakesRefreshInvalidGrant`; `accessTokenIsNotARefreshToken`.
  - Consulta: `activeAccessTokenGivesGrantId`; `expiredAccessTokenIsEmpty` (1 h + 1 s); `refreshTokenIsEmpty`; `revokedKeyIsEmpty`; `deactivatedPersonIsEmpty`; `unknownOrMalformedIsEmpty` (incluida una clave `odin_…`).
  - Persona: `resolvesWorkerOfGrantKey`; `revokedGrantIsUnauthorized`; `revokedKeyIsUnauthorized`; `removedMembershipIsUnauthorized`.
- [ ] **Step 2:** `cd api && mvn -q -pl odin-application -am test -Dtest='*AuthorizationCodeTest,RefreshAccessTokenTest,IntrospectAccessTokenTest,ResolveGrantActorTest' -Dsurefire.failIfNoSpecifiedTests=false` → falla.
- [ ] **Step 3:** implementar. `TokenMinter.mint(OAuthGrant) → TokenPair` guarda un `ACCESS` y un `REFRESH` con sus caducidades; el canje marca el código con `markCodeUsed` y, si ya estaba usado, anula la autorización de `code.grantId()`; el refresco marca con `markTokenUsed` y, si ya estaba usado, anula la autorización.
- [ ] **Step 4:** el mismo comando pasa; `mvn -q -pl odin-application -am test` en verde.
- [ ] **Step 5:** commit `feat: canje, rotación del refresco y consulta de tokens OAuth`.

### Task 3: Repositorio Postgres y migración

**Files:**
- Create: `api/odin-adapter-postgres/src/main/resources/db/migration/V35__oauth.sql`
- Create: `api/odin-adapter-postgres/src/main/java/com/e2d/odin/adapter/postgres/PostgresOAuthRepository.java`
- Modify: `api/odin-bootstrap/src/main/java/com/e2d/odin/bootstrap/AdapterConfiguration.java` (bean)
- Test: `api/odin-adapter-postgres/src/test/java/com/e2d/odin/adapter/postgres/PostgresOAuthRepositoryIT.java`

**Interfaces:**
- Consumes: `OAuthRepository` (tarea 1).
- Tablas `oauth_code`, `oauth_grant`, `oauth_token` (sin RLS, como `access_key` y `admin_chat_key`: se resuelven antes de tener ámbito; `REVOKE ALL … FROM PUBLIC, odin_app; GRANT SELECT, INSERT, UPDATE … TO odin_app`). `code_hash` y `token_hash` únicos; `access_key_id` con referencia a `access_key`.

- [ ] **Step 1:** IT que falla, siguiendo `PostgresIdentityRepositoriesIT`: `savesAndFindsCodeGrantAndTokenByHash`; `markCodeUsedOnlyOnce` (segunda vez `false`); `markTokenUsedOnlyOnce`; `concurrentRotationLetsOnlyOneWin` (dos hilos, un solo `true`); `revokeGrantSetsRevokedAt`.
- [ ] **Step 2:** `cd api && mvn -q -pl odin-adapter-postgres -am verify -Dit.test=PostgresOAuthRepositoryIT` → falla.
- [ ] **Step 3:** migración y repositorio con `ScopedTransactions` y `CompanyScope.all()`, como `PostgresAdminChatKeyRepository`; `markXUsed` con `UPDATE … WHERE id = :id AND used_at IS NULL` y el número de filas.
- [ ] **Step 4:** el IT pasa.
- [ ] **Step 5:** commit `feat: tablas y repositorio de OAuth`.

### Task 4: Rutas web, página de entrada, ruta interna y la autorización en las rutas del trabajador

**Files:**
- Create: `api/odin-adapter-web/src/main/java/com/e2d/odin/adapter/web/oauth/{OAuthMetadataController,OAuthRegisterController,OAuthAuthorizeController,AuthorizePage,OAuthTokenController,OAuthErrorHandler,InternalOAuthController}.java`
- Create: `api/odin-adapter-web/src/main/java/com/e2d/odin/adapter/web/security/InternalCaller.java`
- Modify: `api/odin-adapter-web/src/main/java/com/e2d/odin/adapter/web/security/ActorResolutionFilter.java` (rama `X-Odin-Grant`)
- Modify: `api/odin-adapter-web/src/main/java/com/e2d/odin/adapter/web/security/LoginRateLimiter.java` (constructor con límites)
- Modify: `api/odin-bootstrap/src/main/java/com/e2d/odin/bootstrap/{UseCaseConfiguration,SettingsConfiguration}.java`, `api/odin-bootstrap/src/main/resources/application.yaml`
- Modify: `api/odin-adapter-web/src/test/java/com/e2d/odin/adapter/web/TestWiring.java` (beans OAuth, emisor `https://odin.test`, vuelta `https://claude.ai/api/mcp/auth_callback`, secreto `internal-test-secret`)
- Test: `api/odin-adapter-web/src/test/java/com/e2d/odin/adapter/web/oauth/{OAuthMetadataTest,OAuthFlowWebTest,InternalOAuthTest}.java`

**Interfaces:**
- Consumes: tareas 1 y 2.
- Produces (contrato con el MCP, tarea 6):
  - `POST /internal/oauth/introspect`, cabecera `X-Odin-Internal: <secreto>`, cuerpo JSON `{"token": "…"}` → `200 {"active": true, "grantId": "<uuid>"}` o `200 {"active": false}`; sin secreto válido o con `X-Forwarded-For` → `401`; OAuth apagado → `404`.
  - Rutas del trabajador con `X-Odin-Internal` + `X-Odin-Grant: <uuid>` en vez de `Authorization`.
  - Propiedades: `odin.oauth.issuer` (`ODIN_OAUTH_ISSUER`), `odin.oauth.redirect-uris` (`ODIN_OAUTH_REDIRECT_URIS`, por defecto la de Claude), `odin.oauth.access-ttl` (`PT1H`), `odin.oauth.refresh-ttl` (`P30D`), `odin.mcp-internal-token` (`ODIN_MCP_INTERNAL_TOKEN`).
- Página: formulario `POST /oauth/authorize` con los parámetros como campos ocultos y `access_key`; título «Conectar Odín»; dice «Vas a conectar Odín con <host de la vuelta>»; cabeceras `Content-Security-Policy: default-src 'none'; style-src 'unsafe-inline'; form-action 'self' <origen de la vuelta>; frame-ancestors 'none'`, `X-Frame-Options: DENY`, `Cache-Control: no-store`, `Referrer-Policy: no-referrer`. Éxito: `303` a la vuelta con `code`, `state` e `iss`. Limitador propio: 5 fallos por minuto por prefijo de clave y 30 por IP.

- [ ] **Step 1: pruebas que fallan**
  - `OAuthMetadataTest`: `authorizationServerMetadataMatchesClaudeRequirements` (`issuer == "https://odin.test"`, `code_challenge_methods_supported == ["S256"]`, `token_endpoint_auth_methods_supported == ["none"]`, sin `client_id_metadata_document_supported`, `authorization_response_iss_parameter_supported == true`, rutas `https://odin.test/oauth/…`); `protectedResourceMetadataAtRootAndPath` (`resource == "https://odin.test/mcp"`, `authorization_servers == ["https://odin.test"]`).
  - `OAuthFlowWebTest`: `registerReturns201WithClientId`; `registerRejectsForeignRedirect` (400 `invalid_redirect_uri`); `authorizePageShowsRedirectHostAndEscapesState` (`state="><script>` sale escapado, cabeceras CSP y `X-Frame-Options`); `authorizeWithForeignRedirectShowsErrorWithoutRedirect` (400, sin `Location`); `authorizeWithPlainMethodRedirectsWithError` (`error=invalid_request`, `state`, `iss`); `wrongKeyRerendersFormWith401`; `sixthFailureForSameKeyIs429`; `validKeyRedirects303WithCodeStateAndIss`; `tokenEndpointAcceptsFormAndReturnsNoStore` (`Cache-Control: no-store`, `token_type == "Bearer"`); `tokenErrorsAreRfc6749Json` (400 `{"error":"invalid_grant"}`); `tokenRejectsJsonBody` (415).
  - `InternalOAuthTest`: `introspectWithSecretGivesGrant`; `introspectWithoutSecretIs401`; `introspectWithForwardedForIs401`; `emptyConfiguredSecretNeverMatches` (contexto con secreto vacío y cabecera vacía → 401); `workerRouteWithGrantActsAsWorker` (`GET /v1/me` con `X-Odin-Grant`); `grantHeaderWithoutSecretIs401`; `accessTokenIsRejectedOnWorkerRoutes` (`Authorization: Bearer odin-at_…` en `/v1/me` → 401).
- [ ] **Step 2:** `cd api && mvn -q -pl odin-adapter-web -am test -Dtest='OAuth*Test,InternalOAuthTest' -Dsurefire.failIfNoSpecifiedTests=false` → falla.
- [ ] **Step 3:** implementar. Errores de `/oauth/token` y `/oauth/register` con `OAuthErrorHandler` (`@RestControllerAdvice(assignableTypes = …)`), cuerpo `{"error", "error_description"}`. Escapar con `HtmlUtils.htmlEscape`. La IP, con `ClientAddress.of`.
- [ ] **Step 4:** el mismo comando pasa y `mvn -q -pl odin-adapter-web -am test` sigue en verde (incluidos `AuthenticationTest` e `IsolationTest`).
- [ ] **Step 5:** commit `feat: rutas OAuth, página de entrada y ruta interna para el MCP`.

### Task 5: Integración con Postgres: flujo entero, aislamiento, retirada y OAuth apagado

**Files:**
- Test: `api/odin-bootstrap/src/test/java/com/e2d/odin/bootstrap/{OAuthFlowIT,OAuthOffIT}.java`

**Interfaces:**
- Consumes: tareas 1–4; `AbstractIT`, `ApiClient` de pruebas.

- [ ] **Step 1:** pruebas: `OAuthFlowIT.workerConnectsRefreshesAndKeyRevocationEndsAccess` (registro → página → clave → código → token → introspección → `/v1/me` con la autorización → refresco → reutilización rechazada → el administrador retira la clave → la introspección da `active:false` y la ruta del trabajador 401); `OAuthFlowIT.eachGrantSeesOnlyItsProjects` (dos trabajadores de la misma empresa con proyectos distintos: `/v1/me` con cada autorización lista solo los suyos); `OAuthOffIT.everythingIs404WithoutIssuer` (metadatos, `/oauth/*` e introspección).
- [ ] **Step 2:** `cd api && mvn -q -pl odin-bootstrap -am verify -Dit.test='OAuth*IT'` → falla hasta cablear lo que falte; luego pasa.
- [ ] **Step 3:** commit `test: flujo OAuth con Postgres, aislamiento y retirada`.

### Task 6: MCP como servidor de recursos

**Files:**
- Create: `mcp/src/oauth.ts`
- Modify: `mcp/src/api/client.ts` (`send` con cabeceras; `createGrantApiClient`), `mcp/src/http.ts`
- Test: `mcp/test/http.test.ts` (reescrita), `mcp/test/fakeApi.ts` si hace falta

**Interfaces:**
- Consumes: contrato de la ruta interna (tarea 4).
- Produces:
  - `createGrantApiClient(baseUrl: string, grantId: string, internalToken: string): ApiClient`
  - `introspect(apiUrl: string, internalToken: string, token: string): Promise<string | undefined>` (id de la autorización)
  - `resourceMetadataUrl(issuer: string): string` → `${issuer}/.well-known/oauth-protected-resource/mcp`
  - `startHttpServer(apiUrl: string, port: number, host?: string, oauth?: { issuer?: string; internalToken?: string }): Promise<Server>`; en el arranque, de `ODIN_OAUTH_ISSUER` y `ODIN_MCP_INTERNAL_TOKEN`.

- [ ] **Step 1:** pruebas que fallan en `http.test.ts`: `noTokenIs401WithResourceMetadata` (`WWW-Authenticate: Bearer resource_metadata="https://odin.test/.well-known/oauth-protected-resource/mcp"`); `invalidTokenIs401WithInvalidTokenError`; `nonInitializeWithoutTokenIs401NotBadRequest`; `rawWorkerKeyIs401`; `validTokenOpensSessionAndCallsApiWithGrant` (la API falsa recibe `X-Odin-Grant` y `X-Odin-Internal`, nunca `Authorization`); `refreshedTokenOfSameGrantKeepsSession`; `tokenOfOtherGrantOnOpenSessionIs404`; `withoutIssuerIs401WithoutChallenge`; se conservan `httpMalformedJsonIs400` (con token válido), `httpBodyOverOneMegabyteIs413` y `httpBindsToLoopbackByDefault`.
- [ ] **Step 2:** `cd mcp && npx vitest run test/http.test.ts` → falla.
- [ ] **Step 3:** implementar: en `route`, primero la autenticación; la sesión guarda `grantId`.
- [ ] **Step 4:** `cd mcp && npm run lint && npm test && npm run build` en verde.
- [ ] **Step 5:** commit `feat: el MCP por HTTP valida tokens OAuth y actúa con la autorización`.

### Task 7: Despliegue y demostración de punta a punta

**Files:**
- Modify: `deploy/compose.yaml` (variables OAuth en `api` y `mcp-http`; `panel` depende de `mcp-http`), `deploy/nginx.conf` (`/mcp` sin búfer y `/.well-known/oauth-`, `/oauth/` a la API), `deploy/.env.example`, `deploy/demo/run-demo.sh`
- Create: `mcp/scripts/demo-connector.ts` (paso de la demostración)
- Modify: `mcp/scripts/demo-client.ts` (llamarlo desde `prepare`)

**Interfaces:**
- Consumes: todo lo anterior. En la demostración: `ODIN_OAUTH_ISSUER=http://127.0.0.1:$DEMO_PANEL_PORT`, `ODIN_OAUTH_REDIRECT_URIS=http://127.0.0.1:$DEMO_PANEL_PORT/demo-callback`, `ODIN_MCP_INTERNAL_TOKEN` aleatorio.

- [ ] **Step 1:** `demo-connector.ts` con el cliente OAuth del SDK (`StreamableHTTPClientTransport` con `authProvider`): dos trabajadores de una empresa con un proyecto cada uno; para cada uno, descubrimiento, registro, página (se envía el formulario con su clave y se lee `Location`), `finishAuth`, `listProjects` solo con su proyecto; `refreshAuthorization` rota y el refresco viejo da `invalid_grant`; retirar la clave de uno deja su siguiente llamada en 401; `/internal/oauth/introspect` por el panel da 404 y `/v1/admin/me` sin sesión sigue en 401.
- [ ] **Step 2:** `make demo` → pasan los pasos nuevos y los de siempre.
- [ ] **Step 3:** `make check` en verde (incluido `check-instalacion`).
- [ ] **Step 4:** commit `feat: publicación de /mcp y OAuth por el nginx del panel y demostración con el SDK`.

### Task 8: Guía, plan del piloto y PR de la feature

**Files:**
- Create: `docs/guias/conector-claude.md` (plan individual y Team; qué ve el trabajador; cómo se retira el acceso; marcas)
- Create: `docs/guias/piloto-conector-demo.md` (para SERVER-PRO, con el sí del propietario)

- [ ] **Step 1:** escribir las dos guías.
- [ ] **Step 2:** `codegraph sync`, `make check`, PR `feature/conector-oauth` → `develop` sin mergear (espera el sí del propietario).
