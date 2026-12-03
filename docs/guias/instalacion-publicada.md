# Guía de una instalación publicada

Para quien instala Odín. Sirve cuando una parte de la instalación se publica en internet, por ejemplo el conector para Claude (`docs/guias/conector-claude.md`). Lo de esta guía viene ya puesto: no hay que configurar nada en Odín, solo cumplir lo que pide al proxy de delante.

## Qué queda publicado

En la instalación de una empresa, el proxy de delante publica solo:

- `/mcp`, el conector;
- `/.well-known/oauth-*`;
- `/oauth/`, la página donde el trabajador pega su clave.

El panel y la API de administración siguen en la red local. En la demo del servidor de E2D el panel también es público.

## Qué protege Odín por defecto

| Qué | Cómo |
|---|---|
| IP de cada visitante | El nginx del panel toma la IP del visitante del último valor de `X-Forwarded-For`, el que añade el proxy de delante. Lo que el visitante escriba más a la izquierda no cuenta. Así, los límites por IP son de cada visitante y no de todos: 5 entradas fallidas al panel por minuto, y 30 intentos en la página de la clave. `/mcp`, `/oauth/token` y `/oauth/register` no tienen límite por IP, porque llegan desde las IP compartidas de Anthropic |
| Enlaces solo para la red local | Los enlaces de subida y de originales no se abren a quien llega de fuera por el proxy: responden 404 |
| Cookie de sesión | Lleva `Secure` si `ODIN_PANEL_ORIGIN` es `https://…`. Con `http://`, como en una instalación local, no |
| Documentación de la API | `/v1/openapi.json`, `/v1/docs` y Swagger están apagados: responden 404. El contrato está en `api/openapi.json` |
| Alta y contraseña olvidada | `/v1/setup` y `/v1/setup/admin-password` solo responden contra la API en el propio equipo (`127.0.0.1:8080`). Por el panel o por cualquier proxy, 404 |
| Secreto del lector equivocado | Si el lector OCR rechaza `ODIN_READER_TOKEN`, el registro de la API lo apunta como ERROR una vez y el panel avisa en todas las páginas hasta que se corrija. Los escaneos esperan sin leerse. El aviso aparece al entrar o al recargar el panel |

## Qué tiene que hacer el proxy de delante

- **Añadir la IP del visitante al final de `X-Forwarded-For`.** En nginx: `proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;`. `cloudflared`, Caddy y Traefik lo hacen solos, según su documentación (no comprobado con Odín). Si no la añade, cuenta la que escriba el visitante y los límites por IP se esquivan. Siguen los de 5 fallos por correo y 5 por clave.
- **Terminar el TLS**, redirigir `http` a `https` y, si se quiere, poner HSTS. Odín no lo hace: detrás del proxy todo va por `http`.
- **Hablar con el puerto del panel** (`ODIN_PANEL_PORT`, 8088). Los puertos de la API (8080) y del MCP (8090) se quedan en `127.0.0.1`, como vienen en `deploy/compose.yaml`.
- **Publicar solo las rutas de arriba** en la instalación de una empresa.

Con el panel en `https`, `ODIN_PANEL_ORIGIN` y `ODIN_PUBLIC_URL` llevan esa dirección `https://…`.

## Límites que hay que conocer

- **Equipos que hablan directo con el panel.** El nginx del panel se fía de la cabecera cuando quien conecta tiene una IP privada: el propio equipo, los contenedores de Odín y, si el puerto del panel se publica en la red de la oficina (`ODIN_PUBLIC_URL`), los equipos de esa red. Uno de esos equipos puede elegir la IP con la que cuenta. Así esquiva los límites por IP y deja una IP falsa en el registro de actividad, pero no los límites por correo y por clave. Lo que llega por el proxy de delante no puede hacerlo. Cuando se decida cómo se publica cada oficina (D-096), los `set_real_ip_from` de `deploy/nginx.conf` se pueden cambiar por la dirección del proxy.
- **Enlaces fuera de la oficina.** Un trabajador que abre un enlace de subida o de un original desde fuera recibe 404. Abrirlos fuera de la oficina está pendiente (D-096).

## Cómo se ha comprobado

Comprobado el 3 de diciembre de 2026, con datos ficticios, en una pila desechable: esta versión unida a la del conector (#51), con un nginx delante que hace de proxy y visitantes desde contenedores con IP distintas. Se comprobaron 17 puntos, todos en verde:

- alta por el proxy, 404; desde el equipo, 201;
- dos visitantes no comparten el límite de entrada, y un valor falseado a la izquierda no cuenta;
- un equipo con IP pública que habla directo con el panel no puede falsear su IP;
- documentación, 404;
- cookie con `Secure`;
- aviso del lector con un ERROR en el registro;
- 40 llamadas seguidas a `/mcp`, `/oauth/register` y `/oauth/token` desde una IP, sin 429;
- en la página de la clave, el intento 31 da 429 y otro visitante entra;
- el enlace de subida da 404 desde fuera y 200 desde la red local.

Aparte, con el nginx del panel y un eco de cabeceras: un equipo de una red privada que habla directo con el panel elige la IP que recibe la API.

No se ha comprobado en Linux, donde Docker puede presentar las conexiones de otra forma que en el Mac.
