# Seguridad de una instalación publicada (encargo 38, D-136) · diseño

- Fecha: 2026-12-03. Autor: CTO. Parte de los avisos de la demo del servidor (D-136) y del conector OAuth (encargo 35, D-134, albercv/odin#51, sin unir).
- Marcas: [leído] en el código o la documentación; [ejecutado] comprobado ejecutando; [sin comprobar].
- Objetivo: que una instalación con algo publicado en internet sea segura sin que E2D configure nada a mano (D-019).

## 1. Comprobación previa, sobre `develop` (4df5f591)

1. **IP de los visitantes.**
   - [leído] El nginx del panel pone `X-Forwarded-For $remote_addr` y la API solo se fía de `panel` (`ODIN_TRUSTED_PROXIES`).
   - [ejecutado] Un nginx en un contenedor, con el puerto publicado en `127.0.0.1`, ve `172.24.0.1` (la puerta de enlace de su red) en todo lo que llega del equipo, y la IP del contenedor en lo que llega de la misma red. Docker Desktop en el Mac.
   - [leído] Consecuencia: detrás de un proxy, la API ve a todos con la misma IP privada:
     - el límite de entrada al panel (5 fallos por minuto por IP) es común para todos;
     - también el de la página de la clave de #51 (30 por IP);
     - `LocalNetworkGuard` toma a cualquier visitante por alguien de la red local, así que los enlaces de originales y de subida, que son solo para la red local, se abren desde fuera si el panel está publicado.
2. **Cookie de sesión.** [leído] `SessionController.cookie` la emite con `HttpOnly`, `SameSite=Strict` y `Path=/`, sin `Secure`.
3. **SpringDoc.** [leído] `odin-web.properties` sirve `/v1/openapi.json` y `/v1/docs` (y `/v1/swagger-ui/…`) en cualquier instalación.
4. **Alta y recuperación.** [leído] `/v1/setup` y `/v1/setup/admin-password` solo piden el token de instalación, y el nginx del panel publica todo `/v1/`. `/v1/setup` no tiene límite de intentos.
   - Quien las usa lo hace contra la API en el propio equipo (`curl http://127.0.0.1:8080`, `datos_prueba.py`, `demo-client.ts`), nunca por el panel [leído].
5. **Token del lector equivocado.**
   - [leído] El puente responde 401 en `/health` y en `/read` si el secreto no vale (`serve.py`; contrato: «Afecta a las dos rutas»).
   - [leído] `HttpReaderService.isAvailable()` devuelve `false` sin registrar nada, y `processNext()` sale antes de leer. El ERROR de `read()` ante un 401 no se alcanza nunca.
   - Los escaneos se quedan en `PENDING_READER` sin aviso.

## 2. Decisiones

| Punto | Decisión | Por qué | Descartado |
|---|---|---|---|
| 1. IP real | `real_ip` en el nginx del panel, en el bloque `server`:<br>- `set_real_ip_from` con loopback, las privadas (RFC 1918) y las IPv6 locales únicas;<br>- `real_ip_header X-Forwarded-For`, sin recursión.<br>`$remote_addr` pasa a ser la última dirección de `X-Forwarded-For`, la que añade el proxy de delante. La API no cambia: sigue fiándose solo de `panel` | Quien habla con el nginx del panel es un proceso del equipo (llega por la puerta de enlace de Docker), un contenedor de su red o, si el puerto del panel se publica en la red de la oficina (README, `ODIN_PUBLIC_URL`), un equipo de esa red. Las privadas cubren cualquier red de Docker y cualquier sitio donde esté el proxy de delante, sin configurar nada.<br>Coste: un equipo de la oficina que hable directo con el panel elige la IP con la que cuenta (ver más abajo).<br>Las ubicaciones de #51 (`/oauth/`, `/.well-known/`) usan `$remote_addr`, así que reciben la IP real sin tocar sus líneas | Fiarse de todo (`0.0.0.0/0`): si alguien abre el puerto del panel, cualquiera falsea la IP.<br>Recursión: un visitante de la red local podría falsearla.<br>Recorrer la cabecera en `ClientAddress`: cambia líneas de #51.<br>Fijar la subred en `compose.yaml`: chocan las pilas en paralelo |
| 2. Cookie | `Secure` si `ODIN_PANEL_ORIGIN` empieza por `https://` | `OriginCheckFilter` ya obliga a usar el panel desde ese origen para entrar.<br>El TLS termina antes del nginx del panel, que pone siempre `X-Forwarded-Proto: http` | Leerlo de `X-Forwarded-Proto`.<br>`Secure` siempre: rompe el acceso local por `http://` en algunos navegadores [sin comprobar en Safari] |
| 3. SpringDoc | Apagado por defecto (`springdoc.api-docs.enabled=false`, `springdoc.swagger-ui.enabled=false` en `odin-web.properties`). Lo enciende la prueba del contrato; en desarrollo, `SPRINGDOC_API_DOCS_ENABLED=true` | El contrato ya está en `api/openapi.json`, y los tipos del panel y del MCP salen de ese fichero, no de la API viva | Un perfil de Spring: más configuración para lo mismo |
| 4. Alta y recuperación | 404 si la petición trae `X-Forwarded-For`, es decir, si ha pasado por el proxy del panel. Desde el propio equipo (`curl http://127.0.0.1:8080`) siguen igual | Mismo criterio que la ruta interna de #51, con su mismo método (`ClientAddress.isForwarded`, idéntico y en el mismo sitio para que la unión no choque) | Solo desde `127.0.0.1`: desde el equipo la API ve la puerta de enlace de Docker.<br>Solo en nginx: la API quedaría abierta a cualquier otro proxy |
| 5. Token del lector | `ReaderTokenStatus`, en memoria y en la capa de aplicación:<br>- el cliente del lector lo marca cuando `/health` o `/read` responden 401 y lo quita con un `/health` correcto;<br>- registra ERROR solo al cambiar (el carril pregunta cada 30 s).<br>`GET /v1/admin/me` añade `readerRejectsToken` y el panel lo avisa arriba, en todas las páginas. Los escaneos siguen esperando sin gastar intentos | Es un fallo de configuración, no del documento.<br>No toca `ReaderService` ni `ProcessDocumentsWithReader`, que #49 cambia en las mismas líneas | Cambiar el puerto `ReaderService` o `processNext()`: choca con #49.<br>Preguntar al lector desde la petición del panel: no responde mientras lee |

Requisito del proxy de delante (guía): tiene que poner la IP del visitante al final de `X-Forwarded-For`.
- `cloudflared`, Caddy y Traefik lo hacen solos [leído en su documentación, sin comprobar aquí].
- nginx, con `proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;`.
- Si no lo hace, llega la cabecera que escribe el visitante y el límite por IP se puede esquivar. Queda el de 5 fallos por correo (y el de 5 por clave en la página de #51).

Equipos de la oficina (añadido tras la pila desechable):
- [ejecutado] Un equipo de una red privada que habla directo con el nginx del panel pone en `X-Forwarded-For` la IP que quiera, y es la que recibe la API (también una pública).
- Le sirve para esquivar los límites por IP (5 por minuto al entrar al panel, 30 en la página de la clave de #51) y para dejar una IP falsa en el registro de actividad. No esquiva los de 5 por correo y 5 por clave, ni le da nada que no tenga ya: los enlaces solo para la red local ya los abre.
- Antes de este cambio no podía, porque el nginx del panel ponía su IP. Lo que viene de fuera por el proxy de delante no puede (comprobado en la pila).
- Recomendación: dejarlo así hasta que D-096 fije cómo se publica cada oficina, y entonces cambiar los `set_real_ip_from` por la dirección del proxy de delante, una línea. Sin saber dónde va el proxy, no hay rango fijo que lo separe de los equipos de la oficina.

Sin límite por IP en `/mcp`, `/oauth/token` ni `/oauth/register` (diseño de #51): llegan desde las IP compartidas de Anthropic. Este encargo no lo cambia.

Efecto en los enlaces: `LocalNetworkGuard` deja de abrir originales y subidas a quien viene de fuera, que es lo documentado. Abrirlos fuera de la oficina es el punto 4, pendiente, de D-096: se informa al CEO.

## 3. Coordinación

- **Con #51 (`feature/conector-oauth`):**
  - no se tocan `compose.yaml`, `/mcp` ni las ubicaciones `/oauth/` y `/.well-known/`;
  - en `nginx.conf` solo se añaden líneas al principio del bloque `server`, lejos de las de #51;
  - `ClientAddress.isForwarded` es idéntico al de #51.
- **Con #49 (`feature/primera-carga-panel`):**
  - no se tocan `ProcessDocumentsWithReader` ni el puerto `ReaderService`;
  - #49 avisa en la primera carga de que el lector «no responde», con su `ReaderAvailability`; este encargo dice por qué cuando es un 401;
  - unir los dos estados en uno queda como mejora tras unir ambas.
- **Al unir:** `api/openapi.json` y los dos `types.ts` cambian también en #51 y #49. Se regeneran tras unir; no se mezclan a mano.

## 4. Pruebas

- **Punto 1:**
  - prueba de la instalación (`check-instalacion`) que lee `nginx.conf`: rangos de confianza solo locales, sin recursión, cabecera `X-Forwarded-For`;
  - paso de la demostración por el panel: dos visitantes con IP distintas no comparten límite, y un valor falseado a la izquierda no cuenta.
- **Punto 2:** prueba web con origen `https` (entrar y salir llevan `Secure`) y con `http` (no lo llevan).
- **Punto 3:** prueba de integración con la configuración por defecto: `/v1/openapi.json`, `/v1/docs` y `/v1/swagger-ui/index.html` dan 404.
- **Punto 4:**
  - prueba web: con `X-Forwarded-For`, 404, y la recuperación no gasta intentos;
  - prueba de integración por un puerto real: el filtro de cabeceras de Spring no oculta la cabecera.
- **Punto 5:**
  - cliente del lector: 401 en `/health` marca el estado y devuelve no disponible; 200 lo quita; 401 en `/read`, igual;
  - prueba web de `me`;
  - prueba del panel con el aviso.
- **Pila desechable detrás de un proxy:**
  - unión local, sin subir, de esta feature con #51;
  - un nginx delante, como el de un servidor, y peticiones desde contenedores con IP distintas;
  - un visitante con IP no privada que falsea la cabecera;
  - `/mcp` y la página de la clave del OAuth.
