# Conector remoto de Odín con OAuth 2.1 (encargo 35, D-134) · diseño

- Fecha: 2026-12-03. Autor: CTO. Parte de la opción 1 de `2026-11-13-conector-remoto-design.md` (rama `feature/conector-remoto`).
- Marcas: [leído] en la documentación oficial o en el código; [ejecutado] comprobado ejecutando; [sin comprobar].

## 1. Qué se construye

Un trabajador añade en Claude el conector `https://<dominio>/mcp`, pulsa «Conectar», pega una vez su clave personal de Odín en una página de Odín y vuelve a Claude. Desde ahí cada llamada actúa como esa persona, con sus proyectos. En Team y Enterprise el propietario de la organización añade el conector y cada miembro se conecta con su clave.

Sin cabeceras fijas ni claves en la URL (D-134). Quien autoriza es el Odín de cada cliente (D-019).

## 2. Lo que dicen las fuentes (comprobado el 2026-12-03)

**Claude** [leído: `claude.com/docs/connectors/building/authentication.md`, `.../custom/remote-mcp.md`, `support.claude.com/en/articles/11175166`, `platform.claude.com/docs/en/api/ip-addresses`]:
- llama desde la nube de Anthropic a un servidor público, solo por el puerto 443; salida desde `160.79.104.0/21` y `153.61.208.0/20`;
- descubre con un `401` que lleve `WWW-Authenticate: Bearer resource_metadata="…"`; si no, prueba `/.well-known/oauth-protected-resource/<ruta>` y la raíz;
- el `resource` de esos metadatos tiene que ser exactamente la URL del servidor MCP;
- metadatos del servidor de autorización RFC 8414 u OpenID;
- PKCE `S256` siempre, y exige `code_challenge_methods_supported: ["S256"]`;
- usa CIMD solo si los metadatos traen `client_id_metadata_document_supported: true` y `none` en `token_endpoint_auth_methods_supported`; si no, registro dinámico (DCR);
- vuelta: `https://claude.ai/api/mcp/auth_callback`;
- el punto de token acepta `application/x-www-form-urlencoded`; `invalid_grant` si el refresco no vale; rotación del token de refresco en clientes públicos; refresca al recibir `401` y hasta cinco minutos antes de caducar;
- en Team y Enterprise lo añade el propietario y cada miembro se conecta aparte; las cabeceras fijas son la misma credencial para toda la organización.

**MCP** [leído: especificación 2025-11-25 y la vigente 2026-07-28]:
- el servidor MCP es servidor de recursos OAuth 2.1 y solo acepta tokens emitidos para él;
- el cliente manda `resource` (RFC 8707) en la autorización y en el token;
- el servidor MCP no reenvía a otro servicio el token que recibe;
- el servidor de autorización rota el refresco en clientes públicos y emite tokens de acceso cortos;
- en 2026-07-28 el DCR queda obsoleto y se recomienda el parámetro `iss` (RFC 9207) en la respuesta de autorización.

## 3. Decisiones

| Tema | Decisión | Por qué | Descartado |
|---|---|---|---|
| Quién es el servidor de autorización | La API de Odín (Java), con dominio, casos de uso y adaptadores como el resto | Es dueña de las claves, de su retirada y del aislamiento | El MCP como servidor de autorización: tendría que guardar la clave en claro o tener base propia |
| Cómo actúa el MCP como el trabajador | Consulta cada token a la API por una ruta interna (`/internal/oauth/introspect`) y recibe el id de la autorización; llama a la API con ese id y un secreto interno (`ODIN_MCP_INTERNAL_TOKEN`). La API resuelve en cada llamada la autorización, la clave y la persona | La especificación prohíbe reenviar el token; así el token solo vale en `/mcp`. Una clave retirada, una persona dada de baja o un miembro quitado caen en el mismo sitio (`ResolveActor.worker`) | Reenviar el token a `/v1`: el token valdría fuera de `/mcp` y la especificación lo prohíbe |
| Registro de clientes | Solo DCR, sin guardar nada: `/oauth/register` comprueba las direcciones de vuelta y devuelve un `client_id` | Es lo que hace Claude cuando no se anuncia CIMD [leído], la vuelta es conocida y se puede probar entero antes del piloto con el cliente del SDK de MCP. Al no guardar nada no hay registro masivo que limitar (sustituye al «DCR con límite» del diseño) | CIMD ahora: Odín tendría que descargar una URL que elige quien llama (SSRF y salida a internet desde la oficina) y la URL de Claude no está publicada. Se añade cuando Claude deje el DCR o publique su URL |
| Frontera de seguridad del cliente | Lista de direcciones de vuelta permitidas (`ODIN_OAUTH_REDIRECT_URIS`), coincidencia exacta, solo `https` o `localhost`. Por defecto, la de Claude | Corta a la vez el robo del código, la redirección abierta y el registro masivo | Confiar en el nombre que manda el cliente |
| Lo que ve el trabajador | La página dice a qué dominio vuelve (`claude.ai`), nunca un nombre que mande el cliente | Lo pide la especificación y evita engaños | — |
| Tokens | Opacos y aleatorios (32 bytes), guardados solo como SHA-256, con formato que nunca confunde con una clave de trabajador (`odin-at_`, `odin-rt_`, `odin-code_`) | Mismo patrón que la clave del chat del administrador; sin JWT ni dependencias nuevas | JWT: no hace falta validar fuera de la API |
| Duración | Acceso `PT1H` y refresco `P30D` (`ODIN_OAUTH_ACCESS_TTL`, `ODIN_OAUTH_REFRESH_TTL`); el código, 5 minutos y un solo uso. Cada refresco da uno nuevo y anula el anterior; usar uno ya rotado anula toda la autorización | Rotación de OAuth 2.1. Con 30 días sin usarlo, el trabajador vuelve a pegar la clave | Refresco sin caducidad |
| `resource` | Se acepta ausente (vale el del servidor); si viene, tiene que ser `<emisor>/mcp` o da `invalid_target` | Claude no dice si lo manda [leído] | Exigirlo: rompería un cliente que no lo mande |
| Emisor | `ODIN_OAUTH_ISSUER`, sin ruta. Sin él, OAuth está apagado: las rutas dan 404 y `/mcp` rechaza todo | `ODIN_PUBLIC_URL` sirve para los enlaces de originales y subida, y abrirlos fuera de la oficina es una decisión pendiente (D-096, punto 4) | Leerlo de la cabecera `Host` |
| HTTP del MCP | Ya no acepta claves `odin_…` directas, solo tokens OAuth | Si no, el camino de la cabecera fija seguiría abierto (D-134). Nadie lo usa así: Claude Desktop va por stdio [leído: `desplegar.sh`, `run-demo.sh`] | — |
| Límites | En la página de entrada: 5 fallos por minuto por clave (su prefijo) y 30 por IP, en un limitador propio, aparte del de entrada al panel | Los navegadores de una oficina salen por la misma IP, y tras un proxy pueden llegar todos con la del proxy. Con 5 por IP bastaría un intruso para dejar sin entrar a toda la oficina, y compartirlo con el panel bloquearía también al administrador. En `/mcp`, `/oauth/token` y `/oauth/register` no hay límite por IP: llegan desde las IP compartidas de Anthropic | Límite por IP en `/mcp` |
| Registro | La entrada correcta queda en el registro de actividad (`OAUTH_CONNECTED`, con el prefijo de la clave). Los fallos y los bloqueos van al log con IP y prefijo, nunca la clave | — | — |
| Ruta interna | Fuera de `/v1/`, rechaza toda petición que traiga `X-Forwarded-For` y exige el secreto (vacío nunca coincide) | El nginx del panel publica todo `/v1/` en la demo | — |

## 4. Rutas

Publicadas (lo único que sale a internet en un cliente; en la demo el panel ya es público):
- `/mcp` → servicio `mcp-http`;
- `/.well-known/oauth-protected-resource`, `/.well-known/oauth-protected-resource/mcp` y `/.well-known/oauth-authorization-server` → API;
- `/oauth/authorize` (página), `/oauth/token`, `/oauth/register` → API.

Internas, solo en la red de Compose: `POST /internal/oauth/introspect` y las rutas del trabajador con la autorización (`X-Odin-Grant`).

Metadatos del servidor de autorización: `issuer`, `authorization_endpoint`, `token_endpoint`, `registration_endpoint`, `response_types_supported: ["code"]`, `grant_types_supported: ["authorization_code", "refresh_token"]`, `code_challenge_methods_supported: ["S256"]`, `token_endpoint_auth_methods_supported: ["none"]`, `authorization_response_iss_parameter_supported: true`. Sin `client_id_metadata_document_supported`.

## 5. Flujo

1. Claude llama a `/mcp` sin token → `401` con `WWW-Authenticate: Bearer resource_metadata="<emisor>/.well-known/oauth-protected-resource/mcp"`.
2. Lee los metadatos, se registra en `/oauth/register` y abre en el navegador `/oauth/authorize` con PKCE, `state` y `resource`.
3. Odín valida la vuelta y `client_id` antes que nada: si no valen, página de error, sin redirigir. El resto de errores vuelve a Claude con `error`, `state` e `iss`.
4. El trabajador pega su clave. Si es válida y la persona trabaja en esa empresa, Odín emite un código de un solo uso atado a `client_id`, vuelta, reto PKCE, `resource` y clave, y redirige con `code`, `state` e `iss`.
5. Claude canjea el código en `/oauth/token`: nace la autorización (la familia de tokens), con un token de acceso y uno de refresco.
6. En cada petición a `/mcp`, el MCP consulta el token a la API y obtiene el id de la autorización. La sesión MCP queda atada a esa autorización: otro token de la misma autorización (tras un refresco) sigue en la sesión, y uno de otra recibe `404` para que el cliente abra sesión nueva.
7. Retirada: el administrador retira la clave en el panel; la siguiente consulta del token, el siguiente refresco y cualquier llamada con esa autorización fallan.

## 6. Aislamiento

Cada llamada resuelve la persona con `ResolveActor.worker(userId, companyId)` de la clave de la autorización, como con la clave directa. El aislamiento por empresa y proyecto sigue en el cerebro (D-014, D-020, D-047). Se prueba con una autorización de cada trabajador ficticio.

## 7. Pruebas

Primero las pruebas, en cada capa:
- **Dominio y casos de uso:** PKCE S256; código de un solo uso y atado a cliente, vuelta, reto y `resource`; `resource` incorrecto; rotación; reutilización de un refresco rotado (`invalid_grant` y autorización anulada); caducidades; retirada de la clave; persona desactivada.
- **Web:** metadatos (incluido que `issuer` es idéntico al configurado, que CIMD no se anuncia y que están `none` y `S256`); token con formulario; página con vuelta no permitida; límites; ruta interna sin secreto, con secreto vacío o con `X-Forwarded-For`; OAuth apagado sin emisor.
- **Integración con Postgres:** repositorio y flujo completo; aislamiento con dos trabajadores.
- **MCP:** `401` con `WWW-Authenticate` sin token, con token no válido y en peticiones que no son `initialize`; sesión atada a la autorización; claves `odin_` rechazadas.
- **De punta a punta en `make demo`:** el cliente OAuth del SDK de MCP hace descubrimiento, registro, autorización, canje, una herramienta y refresco contra la pila real; y dos trabajadores no ven lo del otro.

## 8. Fuera de este encargo

- CIMD (cuándo: arriba).
- `readOnlyHint` en las herramientas (para ChatGPT).
- Lista de IP permitidas de Anthropic en `/mcp`.
- Purga de tokens caducados.
- Cómo se publica cada oficina: túnel de Cloudflare o publicación directa (D-096). Este diseño solo fija qué rutas se publican.
- Claude Code (vuelta por `localhost`): basta con añadirla a `ODIN_OAUTH_REDIRECT_URIS`, sin probar.
