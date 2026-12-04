# Guía del conector de Odín para Claude

Para el trabajador y para quien administra Claude en la empresa. Con el conector, el trabajador usa Odín desde Claude (web, escritorio o móvil) sin instalar nada: añade una dirección y pega su clave personal una vez.

Las peticiones van de Claude al servidor de Odín de la empresa. E2D no está en medio. Lo que Odín devuelve a Claude lo procesa Claude, igual que con el conector de escritorio.

## Qué hace falta

- **La dirección del conector**: la dirección pública de Odín con `/mcp` al final, por ejemplo `https://odin.ejemplo.test/mcp`. Hay que copiarla tal cual, sin barra final. La da quien administra Odín.
- **La clave personal del trabajador** (empieza por `odin_`). La emite el administrador de Odín en el panel, en la ficha de la persona. Es la misma clave que usa el conector de escritorio.
- En Odín, el conector encendido (`ODIN_OAUTH_ISSUER` configurado). Si no lo está, Claude no encuentra el conector.

La clave de administrador para el chat no sirve aquí: el conector solo acepta claves de trabajador.

## Plan individual (Free, Pro o Max)

1. En Claude, abre la configuración de conectores y añade un conector personalizado.
2. Nombre: `Odín`. Dirección: la del conector.
3. Deja vacíos el identificador y el secreto de cliente de las opciones avanzadas: Claude se registra solo.
4. Pulsa **Conectar**. Se abre la página de Odín (ver «Qué ve el trabajador»).

Los nombres exactos de los menús de Claude pueden cambiar; se comprueban en el piloto.

## Plan Team o Enterprise

1. Quien administra la organización en Claude añade el conector una vez para todos, con el nombre y la dirección de arriba.
2. Cada persona va después a sus conectores, pulsa **Conectar** en Odín y pega **su propia** clave.

Cada persona entra con su clave, así que cada una ve solo las comunidades a las que tiene acceso en Odín. Compartir organización en Claude no comparte lo que se ve en Odín.

## Qué ve el trabajador

1. Al pulsar **Conectar** se abre una página de Odín titulada «Conectar Odín». Dice con qué se va a conectar («Vas a conectar Odín con claude.ai») y pide la clave de acceso.
2. Pega la clave y pulsa **Conectar**. Vuelve a Claude con el conector activo.
3. Claude no ve la clave: recibe un permiso propio, que deja de valer si se revoca la clave.
4. En el chat, Claude usa las herramientas de Odín (buscar, leer una página, comprobar una cita…) con lo que esa persona puede ver.

Si la página dice que la clave no es válida, la clave está mal copiada, revocada, o la persona ya no está activa en la empresa: hay que pedir una nueva. Tras cinco intentos fallidos con la misma clave en un minuto, la página pide esperar un minuto.

## Cuándo hay que volver a pegar la clave

- Tras **30 días sin usar** el conector.
- Si el administrador **revoca la clave** (hará falta una clave nueva).
- Si Odín ve que alguien reutiliza un permiso ya renovado. Lo corta por seguridad, aunque haya sido un fallo de red.

Mientras se usa, Claude renueva el permiso solo, cada hora, sin pedir nada.

## Cómo se retira el acceso

| Quién | Qué hace | Efecto |
|---|---|---|
| Administrador de Odín | Revoca la clave de la persona en el panel | El conector deja de funcionar en la siguiente petición, también en una conversación abierta. Claude pide conectar de nuevo y la clave vieja ya no sirve. |
| Administrador de Odín | Quita a la persona de la empresa o la desactiva | Igual que revocar la clave. |
| Trabajador | Desconecta o quita el conector en Claude | Claude borra su permiso. En Odín el permiso queda sin uso y caduca solo (1 hora el de acceso, 30 días el de renovación). |
| Administrador de Claude (Team o Enterprise) | Quita el conector de la organización | Nadie de la organización puede usarlo desde Claude. |

Para cortar el acceso de inmediato, la vía segura es **revocar la clave en el panel de Odín**: no depende de Claude.

En el registro de actividad del panel queda cada conexión como «IA conectada con la clave (conector)». En «Ver detalles» salen el prefijo de la clave y el sitio al que se conectó (`claude.ai`).

## Lo que no cubre

- Claude Code: su vuelta es en `localhost`, que este conector no admite. En Claude Code se sigue usando el MCP local con la clave.
- La dirección del conector tiene que ser pública por https. En la instalación de una empresa solo se publican `/mcp`, `/.well-known/oauth-*` y `/oauth/`: el panel y la API de administración siguen en la red local. En la demo del servidor de E2D el panel ya es público. Cómo se publica cada oficina (túnel o publicación directa) está pendiente (D-096).
