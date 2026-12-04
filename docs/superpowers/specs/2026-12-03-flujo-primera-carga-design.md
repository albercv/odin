# Flujo de la primera carga: clasificar sin esperar a los escaneos y arreglos menores (encargo 39, D-136 H4 y H5)

## Problema

- **H4.** Con `ODIN_READER_URL` configurado, los escaneos en `PENDING_READER` o `READER_PROCESSING` cuentan como «leyéndose»:
  - «Lista terminada» da 409 y la clasificación espera, aunque el lector esté apagado.
  - En la demo, 338 escaneos bloquearon 2.626 documentos ya leídos. Para seguir hubo que vaciar la variable y reiniciar la API, y un administrador no puede hacer eso.
  - Con el modelo local configurado, la clasificación espera además a que la cola del lector esté vacía (`readerQueueBusy` cuenta `PENDING_READER`). Con el lector apagado, eso es esperar para siempre.
- **H5.**
  - Antes de clasificar, «Sin ubicar» enseña todos los documentos y parece un fallo.
  - `make primera-carga` abre el lote antes de preguntar «¿Seguir?».
  - Los avisos de PDFBox («Using fallback font …») tapan el registro.

## Decisiones

1. **«Clasificar sin esperar a los escaneos» es «Lista terminada» con una opción, sin estado nuevo en el lote.**
   - Ruta: `POST …/project-list/close?withoutScans=true`. Solo cambia la comprobación de «leyéndose» de esa petición: los escaneos sin texto no cuentan. Lo demás que se lee (un PDF con texto en `PROCESSING`) sigue bloqueando. Se audita como siempre, con el detalle `withoutScans`.
   - **Con la lista terminada, los escaneos ya no bloquean la clasificación.** Si la lista se terminó de la forma normal, no quedaba ningún escaneo por leer, y la subida ya estaba cerrada. Así que un escaneo sin texto tras «Lista terminada» solo puede venir de haberlos aplazado. No hace falta columna.
   - **Un solo sitio:** `IntakeBatches.counts(documents, installation, batch)` aplica `withoutReader()` si no hay lector o si la lista está terminada.
   - `awaitingReader` cuenta `PENDING_READER` y también `READER_PROCESSING`: son los escaneos que aún no tienen texto.
2. **Lo que la clasificación deja de cada documento (V37, `intake_classified_document`).**
   - Una fila por documento clasificado, con:
     - su grupo de duplicados: el proyecto propuesto único, `''` si no tiene ninguno, o NULL si es ambiguo y no se compara;
     - el número de ficha si es ficha de caso;
     - si es escaneo;
     - la firma MinHash (64 `long`, 512 bytes);
     - los números de póliza propio y sustituido.
   - Se escribe en la primera pasada, en la misma transacción que sus propuestas.
   - Es la marca de «ya clasificado». Un documento sin propuestas también la tiene, así que no se repite en cada pasada.
   - Nunca guarda texto.
3. **Pasada tardía en `IN_REVIEW`.**
   - **Qué se clasifica:** los documentos `READY`, pendientes y sin fila. Son los escaneos que el lector acaba de leer, o un documento reintentado. Vale en cualquier lote en revisión.
   - **Propuestas:** las del documento (proyecto, ficha, tipo) y su fila, como en la primera pasada.
   - **Enlaces de caso:**
     - el documento tardío contra las fichas de su proyecto, leídas de las filas;
     - si el tardío es una ficha, los documentos pendientes de su proyecto que la citan, leídos por id.
   - **Duplicados:**
     - en cada grupo tocado, las firmas salen de las filas, en orden de `seq`;
     - el grupo de un documento ya colocado es su `project_id` real;
     - solo se juzgan las parejas que tienen un documento tardío;
     - los textos se leen por id, incluidos los documentos ya colocados, para que un escaneo se reconozca igual a un original ya confirmado.
   - **Sobre qué documentos se propone:** solo sobre los que siguen pendientes. Los ya colocados no reciben propuestas nuevas.
   - **No se relee el lote entero:** solo los documentos tardíos y los textos de sus parejas.
4. **Fallos en `IN_REVIEW`.**
   - La marca de inicio, el fallo, el reintento y el bloque del panel del encargo 37 valen también en `IN_REVIEW`.
   - Sin eso, una pasada tardía que falla en bucle volvería a ser un fallo que solo se ve en el registro.
5. **Modelo local con escaneos pendientes en el lote (decisión reversible, para el CEO).**
   - Hoy, con modelo y la cola del lector de la empresa ocupada, el lote espera, para que el OCR y el modelo no estén cargados a la vez.
   - **Si el propio lote no tiene escaneos pendientes:** sigue esperando, como hoy.
   - **Si los tiene:** no espera. Con la cola ocupada clasifica solo con las reglas: varios candidatos dan una propuesta LOW por candidato, como sin modelo. La pasada tardía hace lo mismo.
   - Así el lote no se queda parado horas, y el OCR y el modelo nunca están cargados a la vez.
6. **Panel.**
   - **Lote en lectura, lista sin terminar, y solo escaneos por leer:** botón «Clasificar sin esperar a los escaneos» con «Se clasifica lo que ya tiene texto. Los N escaneos se clasificarán cuando el lector los lea.».
   - **Con la lista terminada (en lectura o en revisión) y N > 0:** «Quedan N escaneos por leer: se clasificarán cuando el lector los lea.».
   - El bloque de progreso y fallo de la clasificación (encargo 37) sale también en revisión, para la pasada tardía.
   - **«Sin ubicar» con el lote en lectura:** «Aún no hay propuestas: el lote se clasifica cuando termines la lista de proyectos y acabe la lectura. Hasta entonces salen aquí todos los documentos.».
7. **`make primera-carga`:** el lote se abre después del «sí». Con «n» no se crea nada.
8. **PDFBox:** un TurboFilter de logback en `odin-bootstrap` (`FallbackFontLogFilter`).
   - Deja pasar la primera vez cada mensaje distinto que empieza por «Using fallback font» y corta sus repeticiones.
   - Guarda como mucho 1.000 mensajes distintos. Pasado ese número, los nuevos salen sin recordarlos.
   - No toca ningún otro mensaje ni nivel. Solo actúa sobre avisos (WARN): ningún error se oculta.
   - `logback-spring.xml` incluye la consola de Spring Boot (`defaults.xml` y `console-appender.xml`) y el filtro. No incluye `base.xml`, que además escribe `spring.log` en el directorio temporal.

## Efectos que se dicen en el informe

- Los lotes que ya estaban en revisión antes de V37 no tienen filas. La primera pasada tardía tras desplegar recorre una vez sus documentos pendientes, por tandas y con la memoria acotada, y escribe las filas. Lo ya propuesto o decidido no se repite (misma clave). Solo puede salir alguna pareja de duplicados nueva si una decisión ya cambió el proyecto de un documento. Es el caso de la demo del servidor.
- La lista se termina con lo descubierto en los textos ya leídos. Un escaneo de una comunidad que no está en la lista queda en «Sin ubicar».
- Si el administrador cierra la carga con escaneos sin leer, esos escaneos no se clasifican al leerse: el lote ya no está en revisión. Es lo de hoy.

## Fuera de alcance

- **D-129:** lo que solo tiene la carpeta se sigue confirmando de uno en uno.
- **Aceptación en bloque y medidor de lectura:** son del encargo 36.
- **Progreso de la clasificación:** es del encargo 37.
