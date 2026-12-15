# Plan del piloto del conector en el servidor de la demo

Para SERVER-PRO. **Nada de esto se ejecuta sin el sí del propietario**, y cada paso que toca el servidor se le confirma antes. Solo datos ficticios: la empresa y las personas de la demo. Ninguna clave ni token se escribe en el chat ni en un registro: se pegan directamente donde van.

## 0. Antes de empezar

- El propietario aprueba la feature `feature/conector-oauth` y su paso a la rama que corre en el servidor (hoy `feature/prueba-cliente`). Al unirla:
  - Comprobar que la migración `V35__oauth.sql` sigue libre en esa rama (y en `feature/primera-carga-panel`). Si otra rama ya usa `V35`, renumerar antes de desplegar.
  - Regenerar `api/openapi.json` y los `types.ts` si chocan con el encargo 36 (los dos añaden valores al contrato).
- Anotar el commit que se despliega: `git rev-parse HEAD` en el servidor, en el informe del piloto.
- Copia de seguridad de la base, los originales y `deploy/.env` antes de tocar nada. Si el servidor se actualiza con `make instalacion-actualizar`, la hace él (`deploy/instalacion/desplegar.sh`); si no, hacerla a mano.

## 1. Configuración (`deploy/.env` del servidor)

- `ODIN_OAUTH_ISSUER=https://<dominio público de la demo>`: el mismo origen que el panel, https y sin barra final.
- `ODIN_MCP_INTERNAL_TOKEN`: generarlo en el servidor (`openssl rand -hex 32`) y escribirlo en el `.env` sin mostrarlo.
- `ODIN_OAUTH_REDIRECT_URIS`: no ponerla. Por defecto valen la de Claude (`https://claude.ai/api/mcp/auth_callback`) y la de ChatGPT (`https://chatgpt.com/connector_platform_oauth_redirect`).

## 2. Nginx del servidor (delante del panel, con el certificado)

Publicar hacia el puerto del panel, además de lo que ya publica:

- `/mcp` con `proxy_http_version 1.1`, `proxy_buffering off` y `proxy_read_timeout` largo (3600 s). Sin búfer: las respuestas del MCP pueden ir en streaming.
- `/.well-known/oauth-` y `/oauth/`.
- **No** publicar `/internal/`. El nginx del panel ya lo devuelve como 404, pero no debe llegar ni a él.

Claude llama desde Internet, solo por el puerto 443. Si el servidor filtra por origen, hay que abrir el conector a Claude (rangos de salida publicados por Anthropic). Esa decisión es del propietario.

## 3. Arranque

Con la orden de siempre. Aunque se nombren los servicios (`up -d postgres api panel`), `mcp-http` arranca también, porque ahora el panel depende de él. Comprobar que `mcp-http` está en marcha: si falta `ODIN_MCP_INTERNAL_TOKEN` con el emisor puesto, no arranca a propósito.

## 4. Comprobaciones sin Claude (solo códigos de estado)

Desde fuera del servidor:

| Petición | Esperado |
|---|---|
| `GET https://<dominio>/.well-known/oauth-protected-resource/mcp` | 200, `resource` igual a `https://<dominio>/mcp` |
| `GET https://<dominio>/.well-known/oauth-authorization-server` | 200, `issuer` igual a `https://<dominio>` |
| `POST https://<dominio>/mcp` sin token | 401 con `WWW-Authenticate: Bearer resource_metadata="…"` |
| `POST https://<dominio>/internal/oauth/introspect` | 404 |
| `GET https://<dominio>/v1/admin/me` sin sesión | 401 |

## 5. Piloto con Claude

1. **Primero, el registro.** Añadir el conector en una cuenta de Claude con la dirección `https://<dominio>/mcp`. Odín no anuncia CIMD, así que Claude debe registrarse por DCR (`POST /oauth/register` con 201 en el registro de la API). Si Claude no se registra, parar y avisar al CTO.
2. **Marta.** Pegar la clave de Marta (la emite el administrador en el panel de la demo; no pasa por el chat). Preguntar «¿qué comunidades tengo?»: salen solo las suyas. Si el navegador se queda parado tras pulsar **Conectar** en la página de Odín, mirar en la consola si hay un bloqueo por `form-action` (la página solo deja enviar el formulario a Odín y al origen de la vuelta de Claude) y avisar al CTO: no se ha probado en un navegador real.
3. **Javier.** En otra cuenta de Claude, con la clave de Javier: ve solo sus dos comunidades.
4. **Nada fuera de lo publicado.** Preguntar por un documento que no está publicado para esa persona: Claude dice que no consta.
5. **Retirada.** Revocar la clave de Javier en el panel. Su siguiente pregunta en Claude falla y Claude pide conectar de nuevo.
6. **Registro de actividad.** Sale «IA conectada con la clave (conector)» por cada conexión; en «Ver detalles», el prefijo de la clave y `claude.ai`. La IP no se guarda. Límite por IP: con el nginx del servidor delante, el del panel pasa a la API la dirección desde la que le llega la conexión (`X-Forwarded-For $remote_addr`, sin `real_ip`): la de ese nginx o la de la red de Docker, nunca la del navegador, así que todas las personas comparten el límite de 30 fallos por minuto por IP de la página de la clave, igual que ya pasa con el acceso al panel. El de 5 por clave sí es de cada persona. Anotarlo en el informe; cambiarlo es otra decisión.
7. **Team.** Si hay una organización Team de prueba, repetir 2 y 3 con el conector añadido por el administrador de la organización.

Criterio de aceptación del encargo: conector añadido con la dirección y entrada con la clave de Marta; con la de Javier, solo sus dos comunidades; nada visible fuera de lo publicado.

## 6. Vuelta atrás

Vaciar `ODIN_OAUTH_ISSUER` y reiniciar `api` y `mcp-http`. El conector queda apagado (sus rutas dan 404 y `/mcp`, 401) y lo demás sigue igual. Las tablas de `V35` se quedan; no estorban.

## 7. Informe

Commit desplegado, resultado de cada paso (estados, no valores), IP observada, si Claude usó DCR y cualquier diferencia entre esta guía y los menús reales de Claude, para corregir `docs/guias/conector-claude.md`.
