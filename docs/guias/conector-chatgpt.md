# Guía del conector de Odín para ChatGPT

Para el trabajador y para quien administra ChatGPT en la empresa. Con el conector, el trabajador usa Odín desde ChatGPT sin instalar nada: añade una dirección y pega su clave personal una vez. Funciona igual que con Claude (`conector-claude.md`).

Las peticiones van de ChatGPT al servidor de Odín de la empresa. E2D no está en medio. Lo que Odín devuelve a ChatGPT lo procesa OpenAI según el plan de ChatGPT (ver «Qué hace OpenAI con los datos»).

**Estado: sin probar con una cuenta real.** Los pasos salen de la ayuda de OpenAI (diciembre de 2026). Los nombres de los menús y los planes se comprueban en el piloto (`piloto-conector-chatgpt.md`).

## Qué hace falta

- **La dirección del conector:** la dirección pública de Odín con `/mcp` al final, por ejemplo `https://odin.ejemplo.test/mcp`. Sin barra final. La da quien administra Odín.
- **La clave personal del trabajador** (empieza por `odin_`). La emite el administrador de Odín en el panel, en la ficha de la persona. Es la misma que para Claude.
- **En Odín:**
  - el conector encendido (`ODIN_OAUTH_ISSUER`);
  - la vuelta de ChatGPT, `https://chatgpt.com/connector_platform_oauth_redirect`. Viene permitida por defecto, junto a la de Claude (D-140). Solo falta si la instalación pone `ODIN_OAUTH_REDIRECT_URIS` sin ella.
  - Si falta la vuelta, ChatGPT no consigue registrarse, y el registro de la API lo dice: «Conector OAuth: dirección de vuelta no permitida en registro: […]». Ahí sale la vuelta que mandó, sin datos de la petición.
- **Un plan de ChatGPT que admita servidores MCP propios,** y siempre desde la web, no desde el móvil:
  - según la ayuda de OpenAI: Business, Enterprise y Edu;
  - **Plus también:** el propietario lo vio el 10-12-2026 en su cuenta;
  - Free, Go y Pro, sin comprobar.

## Plan individual

En Plus sale la opción (comprobado el 10-12-2026). En Free, Go y Pro, sin comprobar.

1. En chatgpt.com (navegador), abre **Plugins** y pulsa **+** y después **Add custom MCP server**.
2. Dirección: la del conector. Autenticación: OAuth. ChatGPT se registra solo en Odín: no hace falta identificador ni secreto de cliente.
3. Lee el aviso de riesgo, marca **I understand and want to continue** y crea el conector.
4. Al usar Odín por primera vez, se abre la página de Odín (ver «Qué ve el trabajador»).

## Plan Business, Enterprise o Edu

1. **El administrador del espacio de ChatGPT** crea el conector una vez, con la dirección de arriba, y lo publica para el espacio.
   - En Business, solo administradores y propietarios pueden crearlo y publicarlo.
   - En Enterprise y Edu, el administrador puede dar a otros el permiso «Create plugins with MCPs», que viene apagado.
   - Lo publica siempre un administrador.
2. **Cada persona,** al usarlo por primera vez, pasa por la página de Odín y pega **su propia** clave.

Que cada persona entre con su clave está por comprobar: la ayuda de OpenAI no lo dice de forma expresa. Es lo primero que mira el piloto. Si el conector publicado compartiese la conexión del administrador, no se debe usar: todos verían lo de esa clave.

## Qué ve el trabajador

1. Se abre una página de Odín titulada «Conectar Odín». Dice «Vas a conectar Odín con ChatGPT» y pide la clave de acceso.
2. Pega la clave y pulsa **Conectar**. Vuelve a ChatGPT con el conector activo.
3. ChatGPT no ve la clave: recibe un permiso propio, que deja de valer si se revoca la clave.
4. En el chat, ChatGPT usa las herramientas de Odín con lo que esa persona puede ver. Para guardar algo (una ficha, añadir a un expediente), ChatGPT pide aprobación.

Si la página dice que la clave no es válida, está mal copiada o revocada, o la persona ya no está activa: hay que pedir una nueva. Tras cinco intentos fallidos con la misma clave en un minuto, la página pide esperar un minuto.

## Cuándo hay que volver a pegar la clave

Igual que en Claude:

- tras 30 días sin usar el conector;
- si se revoca la clave;
- si Odín ve que alguien reutiliza un permiso ya renovado.

## Cómo se retira el acceso

| Quién | Qué hace | Efecto |
|---|---|---|
| Administrador de Odín | Revoca la clave de la persona en el panel | El conector deja de funcionar en la siguiente petición. ChatGPT pide conectar de nuevo y la clave vieja ya no sirve. |
| Administrador de Odín | Quita a la persona de la empresa o la desactiva | Igual que revocar la clave. |
| Trabajador | Desconecta el conector en los ajustes de Plugins de ChatGPT | ChatGPT deja de usar su permiso. En Odín caduca solo (1 hora el de acceso, 30 días el de renovación). |
| Administrador del espacio de ChatGPT | Despublica o borra el conector | Nadie del espacio puede usarlo desde ChatGPT. |

Para cortar el acceso de inmediato, la vía segura es **revocar la clave en el panel de Odín**: no depende de ChatGPT.

En el registro de actividad del panel queda cada conexión como «IA conectada con la clave (conector)», con el prefijo de la clave y el sitio (`chatgpt.com`).

## Qué hace OpenAI con los datos

Según OpenAI (diciembre de 2026). Lo confirma la validación legal (D-022).

- **Business, Enterprise y Edu:** por defecto no entrena con lo que llega de las aplicaciones conectadas. La retención la decide el administrador del espacio.
- **Planes individuales:** puede entrenar con ello si está activado «Mejorar el modelo para todos» (Ajustes, Controles de datos), que viene activado por defecto.
- **En todos los planes:** valorar una respuesta con el pulgar puede hacer que se use la conversación entera.

Fuentes: `help.openai.com/en/articles/11487775`, `7730893` y `12584461`; `openai.com/enterprise-privacy`.

## Lo que no cubre

- **La aplicación del móvil:** según OpenAI, los servidores MCP propios solo se añaden en la web.
- **Desde qué IP llama ChatGPT:** OpenAI publica sus rangos de salida en `https://openai.com/chatgpt-connectors.json`. Si la instalación filtra por origen, decide el propietario.
- **Lo que tiene que estar en internet:** como con Claude, la dirección es pública por https, y en la instalación de una empresa solo se publican `/mcp`, `/.well-known/oauth-*` y `/oauth/`.
