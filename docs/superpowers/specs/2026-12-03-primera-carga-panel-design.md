# Primera carga en el panel: aceptar en bloque y medidor del avance (encargo 36, D-135)

Estado: diseño del CTO, 2026-12-03. Parte de `develop` 4df5f591. Sin migraciones.

## 1. Aceptar en bloque los proyectos propuestos (solo panel)

`IntakeCandidates.tsx`, paso «1. Lista de proyectos», mientras la lista no esté terminada.

- **Paginación solo en el panel** con `usePagedList` y `Pagination`, 10 por página, como las listas del encargo 15. La API no cambia. Sin buscador: no se pidió y así «Seleccionar todos» no depende de un filtro.
- **Casillas** en el nombre de cada candidato «Por decidir» (`aria-label` «Seleccionar <nombre>»). Los decididos no llevan casilla.
- **«Seleccionar todos (N por decidir)»**: una casilla que marca o desmarca **todos** los «Por decidir» de la lista, no solo los de la página. Dice cuántos son.
- **Acciones en bloque** sobre lo seleccionado: «Crear K» y «Rechazar K», con confirmación (`useConfirm`). «Unir» sigue de uno en uno, y también siguen los botones de cada fila.
- **Nombres que ya existen:** la API rechaza el lote entero si se crea un candidato con el nombre de un proyecto que ya existe («Ya existe un proyecto llamado X: únelo a él»). Antes de mandar, el panel aparta esos nombres (comparación sin mayúsculas, como la API) y los nombra bajo la barra («Ya existen con ese nombre y se unen de uno en uno: …»). «Crear K» cuenta solo los que se pueden crear; los apartados se quedan seleccionados.
- **Más de 500 seleccionados:** se mandan en tandas de 500 (el máximo de `ConfirmProjectCandidatesRequest`), una tras otra. Cada tanda es todo o nada. Si una falla, se para, se recarga la lista y el aviso dice cuántos se aplicaron y por qué falló el resto («Se aplicaron 500 de 742; el resto no: …»). Es la misma función (`sendInChunks`) que ya usaba «Confirmar grupo» en `IntakeGroups.tsx`, que pasa a compartirla: su aviso cambia de «Se aplicaron 1 de 3 partes (500 propuestas)…» a «Se aplicaron 500 de 1001; el resto no: …». Nada más cambia allí (D-129 intacto).
- **Selección:** se guarda por nombre. Lo que deja de estar «Por decidir» sale de la selección (se calcula al pintar, sin efecto aparte).
- **D-129 no cambia:** esto es la lista de proyectos. Los documentos colocados solo por la carpeta se siguen confirmando de uno en uno en «2. Proyectos».

## 2. Medidor del avance de la lectura (API y panel)

### API (sin migraciones)

- `IntakeCounts` gana `read` (documentos `READY`) y `failed` (`FAILED`), sin retirar. Así «leídos» significa lo mismo con lector OCR y sin él; el panel no lo deduce de `reading`.
- `Responses.IntakeBatchView` enseña `read`, `failed` y `awaitingReader` (ya existía en el dominio, `PENDING_READER`). `reading` no cambia de significado.
- **Aviso nuevo `READER_NOT_RESPONDING`:** «El lector OCR no responde: los escaneos esperan a que vuelva y se leerán entonces.» Sale solo si hay lector configurado, quedan escaneos esperando (`awaitingReader > 0`) y la última comprobación del carril del lector falló.
  - El estado lo anota el carril del lector (`ProcessDocumentsWithReader.processNext`, cada `odin.reader.poll-interval`, 30 s por defecto) en `ReaderAvailability`, en memoria, con tres valores: sin saber, responde y no responde. Tras arrancar no se sabe y no se avisa.
  - No se pregunta a `/health` desde la petición del panel: el puente del lector no contesta mientras lee, y daría «no responde» con el lector trabajando.
  - **Límite:** si el lector se cuelga a mitad de una lectura sin cortar la conexión, el aviso no sale hasta que vence el tiempo de lectura (`odin.reader.timeout`, 30 min).
  - El bean de `ReaderAvailability` existe siempre (el carril del lector es condicional y `GetIntakeBatch` no).

### Panel

- En `IntakeSummary`, encima de «Recuentos», una sección «Lectura» con una barra (`<progress>`, etiquetada) y «R de U documentos leídos». Aparte: «N escaneos esperan al lector OCR» y «F no se pudieron leer», solo si hay. Con 0 subidos no hay barra.
- **Páginas:** no. Odín no sabe cuántas páginas tiene un documento hasta leerlo, así que no hay total sin coste.
- **Tiempo restante:** no. No hay medición del ritmo de lectura; no se estima.
- **Se pone al día solo** cada 10 s mientras el lote está `OPEN` o `READING`: solo vuelve a pedir el lote, no la lista ni los proyectos, así que no toca la selección ni la página. Se para al salir de la página.
- `useLoad` borra el error cuando una carga posterior sale bien; si no, un fallo de un sondeo dejaría el aviso para siempre.
- «Lista terminada: clasificar» dice «Aún quedan N documentos por leer» en vez de «Aún se están leyendo N»: con el lector apagado, los escaneos esperan y no se están leyendo.

## 3. Para el propietario (no se cambia aquí)

- Con lector configurado y apagado, la lista no se puede dar por terminada mientras queden escaneos esperando (hoy, 338 en la demo). Es lo que hay en `develop`; el medidor y el aviso lo explican. Si se quiere poder terminarla sin ellos, es otro cambio y lo decide el propietario.

## 4. Pruebas

- API: `IntakeUploadTest` (recuentos con y sin lector, aviso), prueba unitaria de `ReaderAvailability` y del carril, `IntakeUploadIT` (SQL), `IntakeControllerTest` (campos nuevos), `OpenApiContractIT` (contrato regenerado).
- Panel: Vitest en `Intake.test.tsx` y en el módulo de tandas; Playwright nuevo `e2e/primera-carga.spec.ts` con respuestas fijas de la API (como `openIntake` en `visual.spec.ts`) y comprobación de accesibilidad con axe.
- Pila desechable con `~/OdinPruebaCliente/datos` (sin la carpeta `verdad`) y el lector apuntando a un puerto muerto, para ver el aviso.

## 5. Choque con el encargo 35

El 35 también toca la API. Ficheros que pueden chocar al unir: `api/openapi.json`, `panel/src/api/types.ts`, `mcp/src/api/types.ts`, `Responses.java`, `UseCaseConfiguration.java` y `TestWiring.java`. Al unir, se regeneran el contrato (`-Dodin.updateOpenApi=true` en `OpenApiContractIT`) y los tipos (`npm run generate:types`), sin mezclar a mano.
