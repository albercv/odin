# Plan del piloto del conector con ChatGPT en el servidor de la demo

Para SERVER-PRO y para el propietario. Encargo 40 (D-140). **Nada de esto se ejecuta sin el sí del propietario**, y cada paso que toca el servidor se le confirma antes. Solo datos ficticios: la empresa y las personas de la demo. Ninguna clave ni token se escribe en el chat ni en un registro: se pegan directamente donde van.

Sigue al piloto con Claude (`piloto-conector-demo.md`), que **no se puede romper**: su fase B sigue pendiente. La cuenta es el ChatGPT Plus del propietario: en su web, en Plugins, el botón «+» lleva a «Add custom MCP server» (comprobado el 10-12-2026). Con una sola cuenta, Marta y Javier se prueban uno detrás de otro.

**Orden:**

1. SERVER-PRO hace A.1 y A.2, con el sí del propietario.
2. El propietario hace B.
3. SERVER-PRO hace A.3 y, al final, A.4.

## A. Para SERVER-PRO

### A.1 Despliegue (con el sí del propietario)

La vuelta de ChatGPT viene en el código, en la lista por defecto (D-140). El código llega a `feature/prueba-cliente` en **un solo commit** (D-141), para poder deshacerlo de una vez. No se edita la lista a mano.

**Antes:**

- Anotar el commit que corre la demo (`git rev-parse HEAD`); tiene que ser `d9cb20ab`.
- **Comprobar que `ODIN_OAUTH_REDIRECT_URIS` no está en `deploy/.env`.** Si está, parar y avisar: manda sobre la lista del código, y deshacer el commit ya no bastaría.
- Hacer una copia de `deploy/.env`.
- Etiquetar la imagen actual de `api` como `:antes-chatgpt`, para poder volver sin construir.

**Desplegar:**

- `git fetch` y pasar al commit unido.
- Construir **solo `api`** y arrancarlo con `up -d api`. `mcp-http`, el panel y postgres no cambian.
- No tocar `ODIN_OAUTH_ISSUER` ni `ODIN_MCP_INTERNAL_TOKEN`. El nginx no cambia: `/mcp`, `/.well-known/oauth-` y `/oauth/` ya están publicados para Claude.
- Con este código, la página de la clave dice «ChatGPT», y una vuelta rechazada queda en el registro de la API («Conector OAuth: dirección de vuelta no permitida en …»), sin datos de la petición.

### A.2 Comprobaciones antes del propietario (solo estados)

Altas de registro dinámico (`POST https://odin.evolve2digital.com/oauth/register`, JSON, `token_endpoint_auth_method` `none`). En Odín no guardan nada.

| `redirect_uris` | Esperado |
|---|---|
| `["https://chatgpt.com/connector_platform_oauth_redirect"]` | 201 |
| `["https://claude.ai/api/mcp/auth_callback"]`: Claude no cambia | 201 |
| `["https://chatgpt.com/connector/oauth/prueba"]` | 400, `invalid_redirect_uri` |
| `["https://evil.example/cb"]` | 400, y una línea de vuelta rechazada en el registro de la API |

Y además:

- `GET https://odin.evolve2digital.com/.well-known/oauth-authorization-server` sigue con `authorization_response_iss_parameter_supported: true`;
- `POST /mcp` sin token da 401;
- el panel da 200.

Si algo no da lo esperado: vuelta atrás (A.4) y avisar al CTO.

### A.3 Mientras y después del propietario: qué anotar (estados, no valores)

- En el registro de acceso del nginx del servidor:
  - `POST /oauth/register`: ¿201 o 400?
  - `GET /oauth/authorize`: copiar **solo** los valores de `redirect_uri` y `resource`. Nunca `state`, `code_challenge` ni `code`;
  - `POST /oauth/token`: estado;
  - `POST /mcp`: estados.
- La IP de origen de `/oauth/register`, `/oauth/token` y `/mcp`, que será la de OpenAI, y la de la página de la clave, que será la del navegador del propietario.
- Si `POST /oauth/register` da 400, ChatGPT manda algo que Odín no acepta: parar y avisar al CTO, con el estado y sin el cuerpo.

### A.4 Al terminar, y vuelta atrás

- **Al terminar, pase o no pase,** se revocan en el panel las claves de Marta y Javier usadas en el piloto y se emiten otras para la fase B de Claude. Así no queda vivo ningún permiso de ChatGPT. Deshacer el código no corta un permiso que ya existe: lo corta revocar la clave.
- **Si pasa,** el commit se queda en la demo.
- **Si no pasa, o hay que deshacer:**
  - **en el servidor, en este orden:**
    1. primero el código: `git checkout d9cb20ab`. Si se arranca `api` con el `compose.yaml` del commit nuevo, compose le pasa la lista nueva, con ChatGPT, aunque la imagen sea la vieja;
    2. después, volver a poner la imagen `:antes-chatgpt` de `api` y arrancarla sin construir: `up -d --no-deps --no-build --force-recreate api`;
  - **en git:** un PR a `feature/prueba-cliente` con `git revert` del commit unido;
  - **la base no se toca:** el cambio no tiene migraciones;
  - **después, comprobar:**
    - el alta con la vuelta de ChatGPT da **400**, que es lo que demuestra que la vuelta atrás ha funcionado;
    - Claude sigue dando 201 en `/oauth/register`;
    - `/mcp` sin token da 401.

## B. Para el propietario, en su ChatGPT Plus

**Antes:**

- Que SERVER-PRO confirme que A.1 y A.2 están hechos.
- Tener abierto el panel de la demo como administrador, para emitir y revocar las claves.
- **Las claves no se pegan nunca en el chat de ChatGPT ni en ningún otro:** solo en la página «Conectar Odín».
- «Mejorar el modelo para todos»: con datos ficticios no bloquea. Si prefiere que OpenAI no entrene con ellos, que lo desactive antes, en Ajustes, Controles de datos.

### B.1 Crear el conector (una vez)

1. En chatgpt.com, en el navegador: Plugins, «+», «Add custom MCP server».
2. Rellenar:
   - **nombre:** `Odín`;
   - **descripción:** «Cerebro digital de la empresa (demo)», o vacía;
   - **dirección (URL):** `https://odin.evolve2digital.com/mcp`, tal cual, sin barra final;
   - **conexión:** directa. **No** usar la opción de túnel («Tunnel»);
   - **autenticación:** OAuth. Si pide identificador o secreto de cliente (Client ID, Client Secret), **dejarlos vacíos**: ChatGPT se registra solo en Odín.
3. Leer el aviso, marcar «I understand and want to continue» y crear («Create as a plugin» o el botón que salga).
4. Si da error al crear: hacer una captura del mensaje y parar. Avisar al CTO.

### B.2 Marta

1. En el panel de la demo, emitir una clave para Marta. Copiarla del panel.
2. **En un chat nuevo de ChatGPT**, con el conector de Odín activado, preguntar: «¿Qué comunidades tengo en Odín?».
3. Si pide conectar: se abre la página «Conectar Odín», que dirá «Vas a conectar Odín con chatgpt.com». Pegar la clave de Marta y pulsar **Conectar**.
4. **Comprobar:**
   - **a.** Salen **solo** las comunidades de Marta, las mismas que tiene en el panel. Que se vea que ChatGPT ha usado la herramienta de Odín, y no que contesta de memoria.
   - **b.** Preguntar por un documento que Marta no tiene publicado (el panel dice cuál): ChatGPT dice que no consta.
   - **c.** Escritura: «Guarda en Odín una ficha de conocimiento con este resumen: (un texto ficticio de dos líneas)». Anotar si ChatGPT pide aprobación, si lo hace o si dice que en Plus no puede. Es lo que queda por saber de Plus.
5. Captura de la página «Conectar Odín» y de la respuesta a 4a.

### B.3 Javier (la prueba de identidad)

1. En ChatGPT, en los ajustes de Plugins, entrar en Odín y **desconectarlo** («Disconnect» o parecido). No borrarlo.
2. En el panel, emitir una clave para Javier.
3. **En otro chat nuevo** (no en el de Marta, cuyo historial ChatGPT puede recordar), preguntar: «¿Qué comunidades tengo en Odín?».
4. ChatGPT pide conectar: pegar la clave de **Javier**.
5. **Comprobar:** salen **solo sus dos comunidades**, y ninguna de Marta.
   - **Si sale algo de Marta: es un fallo. Se para el piloto** y se avisa al CTO con capturas. No seguir.
   - Para descartar la memoria de ChatGPT: la respuesta tiene que venir de una llamada a la herramienta de Odín en ese chat. Si hay dudas, mirar en Ajustes, Personalización, si la memoria está activada, y repetir con ella apagada.

### B.4 Retirada

1. En el panel, **revocar la clave de Javier**.
2. En el chat de Javier, volver a preguntar. La petición falla y ChatGPT pide conectar de nuevo.
3. Si se intenta conectar con la clave revocada, la página de Odín dice que la clave no es válida.

### B.5 Qué mandar al CTO

- El plan (Plus) y los nombres reales de los menús y campos del formulario.
- Para cada paso, si pasó o no: B.1, B.2 a/b/c, B.3 y B.4, con las capturas.
- Si ChatGPT pidió aprobación para guardar la ficha y qué hizo.
- Cualquier error, con su texto.

Después, SERVER-PRO hace A.4.

## Criterio de aceptación (encargo 40)

- El conector se añade solo con la dirección, sin cabeceras ni claves en la URL.
- Con la clave de Marta se ve lo suyo; con la de Javier, solo sus dos comunidades.
- Revocar la clave corta el acceso.
