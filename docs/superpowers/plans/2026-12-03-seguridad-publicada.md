# Plan · seguridad de una instalación publicada (encargo 38)

Diseño: `docs/superpowers/specs/2026-12-03-seguridad-publicada-design.md`. Feature: `feature/seguridad-publicada`, desde `develop` (4df5f591). Cada tarea, en su rama `task/seguridad-publicada/…`, unida a la feature por PR. Pruebas primero en cada paso: se ven fallar y luego pasar.

## Tarea 1 · `task/seguridad-publicada/proxy-y-api` (puntos 1 a 4)

1. **SpringDoc apagado.**
   - Prueba: `PublishedDefaultsIT` (sobre `AbstractIT`): `/v1/openapi.json`, `/v1/docs` y `/v1/swagger-ui/index.html` dan 404.
   - Código: `springdoc.api-docs.enabled=false` y `springdoc.swagger-ui.enabled=false` en `odin-web.properties`; `OpenApiContractIT` los enciende con `@TestPropertySource`.
2. **Alta y recuperación solo sin proxy.**
   - Pruebas:
     - `AuthenticationTest`: `/v1/setup` y `/v1/setup/admin-password` con `X-Forwarded-For` dan 404, y la recuperación no apunta un fallo;
     - `ClientAddressTest`: `isForwarded`;
     - `PublishedDefaultsIT`: lo mismo por un puerto real.
   - Código: `ClientAddress.isForwarded` (idéntico al de #51) y la comprobación en `SetupController`.
3. **Cookie `Secure`.**
   - Prueba: `SecureCookieTest` (`@WebMvcTest` con `odin.panel-origin=https://…`): entrar y salir llevan `Secure`; `AuthenticationTest.cookieFlags` comprueba que con `http` no lo lleva.
   - Código: `SessionController` lee `odin.panel-origin`.
4. **IP real en el nginx del panel.**
   - Prueba: `deploy/instalacion/test_nginx_panel.py`: rangos de confianza solo locales (loopback, RFC 1918, ULA), `real_ip_header X-Forwarded-For`, sin `real_ip_recursive on`, y antes de cualquier `location`.
   - Código: directivas `real_ip` al principio del bloque `server` de `deploy/nginx.conf`.
5. **Paso de la demostración** (`mcp/scripts/demo-published.ts`, desde `confirm`), por el panel:
   - dos IP de visitante no comparten el límite de entrada, y un valor falseado a la izquierda no cuenta;
   - `/v1/setup` da 404;
   - `/v1/openapi.json` y `/v1/docs` dan 404.
6. Verificación: `make check-api`, `make check-instalacion`, `make check-mcp` y `make demo`.

## Tarea 2 · `task/seguridad-publicada/lector-401` (punto 5)

1. **Estado del token.** Prueba `ReaderTokenStatusTest`: `update` dice si cambió. Código: `application/document/ReaderTokenStatus`.
2. **Cliente del lector.**
   - Pruebas en `HttpReaderServiceTest`:
     - 401 en `/health` marca el estado y no está disponible;
     - un `/health` correcto lo quita;
     - 401 en `/read` lo marca y sigue lanzando `ReaderUnavailableException`;
     - un 503 no lo cambia.
   - Código: `HttpReaderService` recibe `ReaderTokenStatus` y registra ERROR solo al cambiar.
3. **Configuración.** Bean `ReaderTokenStatus` siempre presente (aunque no haya lector), inyectado en `readerService`.
4. **API.**
   - Prueba: `AuthenticationTest` (o la de `me`): `readerRejectsToken` falso, y verdadero tras marcarlo.
   - Código: `Responses.AdminMe` y `SessionController.me`.
   - Contrato: regenerar `api/openapi.json` (`-Dodin.updateOpenApi=true`) y los `types.ts` del panel y del MCP.
5. **Panel.** Prueba en `AppShell.test.tsx`: aviso visible con `readerRejectsToken`, ausente sin él. Código: aviso en `AppShell`; `readerRejectsToken: false` en los `Me` de las pruebas.
6. **Lector de prueba.** `reader-stub.mjs` exige un secreto si se arranca con `READER_STUB_TOKEN`, para la pila desechable. Sin la variable, como ahora.
7. Verificación: `make check-api`, `make check-panel` y `make check-mcp`.

## Tarea 3 · `task/seguridad-publicada/guia`

1. `docs/guias/instalacion-publicada.md`: qué deja publicado y protegido una instalación, y qué tiene que hacer el proxy de delante.
2. Pila desechable detrás de un proxy, sobre una unión local (sin subir) de la feature con #51:
   - nginx delante;
   - visitantes desde contenedores con IP distintas, uno con IP no privada que falsea la cabecera;
   - `/mcp`, la página de la clave, alta por el panel, documentación, cookie con origen `https`, lector con secreto equivocado.
   - Resultados en el registro técnico (repo OCR). La pila se baja al acabar.

## Al terminar

`codegraph sync`, PR de la feature a `develop` sin unir y con la validación en verde.
