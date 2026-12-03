# Primera carga en el panel (encargo 36) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que el administrador decida en bloque la lista de proyectos de una primera carga y vea cuánto lleva leído y cuánto falta.

**Architecture:** dos ramas `task/primera-carga-panel/…` desde `feature/primera-carga-panel`. A (`aceptar-en-bloque`): solo panel, `IntakeCandidates.tsx` más un módulo puro de tandas. B (`medidor-avance`): API (recuentos `read`/`failed`, `awaitingReader` en la vista, aviso `READER_NOT_RESPONDING` con un estado en memoria que anota el carril del lector) y panel (sección «Lectura», sondeo cada 10 s). Hexagonal como el resto: dominio → aplicación → adaptadores; el panel solo consume la API.

**Tech Stack:** Java + Spring Boot (Maven), PostgreSQL; React 19 + TypeScript, Vitest, Playwright con axe.

**Spec:** `docs/superpowers/specs/2026-12-03-primera-carga-panel-design.md`

## Global Constraints

- Sin migraciones. Sin paginación en la API.
- Máximo de la API por petición de candidatos: 500 decisiones, todo o nada.
- Métodos de 30 líneas como mucho; identificadores en inglés, camelCase; textos del panel en español.
- Comentarios mínimos; solo el porqué.
- Ningún commit lleva atribución a Claude. Mensajes de commit en español.
- Sin tiempo restante ni páginas en el medidor.
- D-129 intacto: en `IntakeGroups.tsx` solo se comparte `sendInChunks` (ver spec).

## Review Focus

- Crear en bloque con un nombre que ya existe como proyecto (con otras mayúsculas): no se manda; se queda seleccionado y la confirmación lo dice (Task A2).
- Un sondeo que falla y el siguiente que sale bien: el aviso de error desaparece (Task B4).
- Un sondeo mientras hay casillas marcadas en la página 2: la selección y la página se conservan (Task B4).
- Lote sin documentos (`uploaded = 0`): no hay barra ni división por cero (Task B4).
- Instalación sin lector: los escaneos que esperan no cuentan como leídos y no sale «no responde» (Task B2).

---

## Rama A: `task/primera-carga-panel/aceptar-en-bloque` (worktree `odin/.worktrees/primera-carga-panel`)

### Task A1: decisiones en tandas

**Files:**
- Create: `panel/src/components/candidateDecisions.ts`
- Test: `panel/src/components/candidateDecisions.test.ts`

**Interfaces:**
- Produces: `export const MAX_DECISIONS = 500;` y `export async function sendInChunks<T>(items: T[], send: (chunk: T[]) => Promise<unknown>, size = MAX_DECISIONS): Promise<void>`.

- [ ] **Step 1: pruebas que fallan**
  - `sendInChunksSplitsIntoChunksOfAtMost500`: 1.201 elementos → `send` recibe 3 llamadas de 500, 500 y 201, en orden.
  - `sendInChunksStopsAtTheFirstFailureAndSaysHowManyWentThrough`: 1.200 elementos, la 2.ª llamada rechaza con `Error('Ya existe un proyecto llamado «X»: únelo a él')` → rechaza con mensaje exacto `'Se decidieron 500 de 1200. El resto no: Ya existe un proyecto llamado «X»: únelo a él'`, y no hay 3.ª llamada.
  - `sendInChunksRethrowsTheOriginalErrorWhenNothingWentThrough`: falla la 1.ª → el mismo mensaje del error, sin prefijo.
- [ ] **Step 2:** `cd panel && npx vitest run src/components/candidateDecisions.test.ts` → FAIL (no existe el módulo).
- [ ] **Step 3:** implementar `sendInChunks` (bucle secuencial con `await`; contador de enviados).
- [ ] **Step 4:** la misma orden → PASS.
- [ ] **Step 5:** commit `feat(panel): decisiones de candidatos en tandas de 500`.

### Task A2: lista paginada, casillas y acciones en bloque

**Files:**
- Modify: `panel/src/components/IntakeCandidates.tsx`
- Test: `panel/src/components/IntakeCandidates.test.tsx` (nuevo; mismo montaje que `pages/Intake.test.tsx`: `mockFetch`, `renderWithProviders(<Intake companyId="c1" />)`, lote `READING` con `projectListClosedAt` sin valor)

**Interfaces:**
- Consumes: `sendInChunks`, `MAX_DECISIONS` (A1); `usePagedList(items, matches, 10)` y `Pagination` como en `Projects.tsx`; `useConfirm` de `ui/ConfirmDialog`.

Comportamiento (textos exactos; `t` = `useProjectTerms()`, con «proyectos» en las pruebas):
- 10 por página; `Pagination` con `label` `Páginas de candidatos`. `usePagedList` con `matches` que nunca se llama (sin buscador): `() => true`.
- Casilla en la celda del nombre, solo si `state === 'PROPOSED'` y la lista no está cerrada: `aria-label` `Seleccionar <nombre>`.
- Barra encima de la tabla, solo con alguno por decidir y la lista abierta: casilla `Seleccionar todos (N por decidir)` (marcada si están todos), texto `K seleccionados` y botones `Crear K` y `Rechazar K` (deshabilitados con K = 0).
- Selección: `Set<string>` de nombres; lo que se pinta y se manda es su intersección con los nombres «Por decidir».
- Crear: separa los nombres que coinciden sin mayúsculas (`toLowerCase`) con algún `projects[].name`. Confirmación: `¿Crear <n> proyectos?` y, si hay apartados, añade ` <m> ya existen con ese nombre y no se crean: únelos uno a uno.` Tras crear, la selección se queda con los apartados.
- Rechazar: confirmación `¿Rechazar <n> candidatos?`.
- Ambas mandan con `sendInChunks(decisions, (chunk) => intake.confirmCandidates(companyId, batchId, chunk))` dentro de `act`, y luego `list.reload(); onChanged();` aunque falle.
- `FinishList`: el texto pasa a `Aún queda 1 documento por leer` / `Aún quedan N documentos por leer`. Actualiza `theListCannotBeFinishedWhileDocumentsAreBeingRead` en `pages/Intake.test.tsx` (`'Aún quedan 3 documentos por leer'`).

- [ ] **Step 1: pruebas que fallan** (25 candidatos `Comunidad 01…25` por decidir y 2 confirmados, salvo que se diga):
  - `candidatesArePagedTenPerPage`: 10 filas y `Página 1 de 3`.
  - `selectAllMarksEveryUndecidedNotOnlyThePage`: marcar `Seleccionar todos (25 por decidir)` → `25 seleccionados`; en la página 3, `Seleccionar Comunidad 25` marcada.
  - `bulkCreateSendsOneRequestWithEverySelected`: seleccionar todos, `Crear 25`, confirmar → un `POST …/project-candidates/confirm` con 25 decisiones `{ name, decision: 'CREATE' }`.
  - `bulkRejectSendsRejections`: marcar dos casillas, `Rechazar 2`, confirmar → cuerpo `{ decisions: [{name:'Comunidad 01',decision:'REJECT'},{name:'Comunidad 02',decision:'REJECT'}] }`.
  - `bulkCreateLeavesOutNamesThatAlreadyExist`: con un proyecto `comunidad 03` en `projects`, `Crear 25` → el diálogo dice `1 ya existen con ese nombre`; el cuerpo lleva 24 y no lleva `Comunidad 03`; tras el envío sigue `1 seleccionados`.
  - `cancellingTheConfirmationSendsNothing`.
  - `moreThan500GoInChunks`: 742 por decidir, seleccionar todos, crear → dos peticiones de 500 y 242.
  - `aClosedListHasNoCheckboxes`: lote con `projectListClosedAt` → sin casillas ni barra.
  - `decidedCandidatesHaveNoCheckbox`.
- [ ] **Step 2:** `cd panel && npx vitest run src/components/IntakeCandidates.test.tsx src/pages/Intake.test.tsx` → FAIL.
- [ ] **Step 3:** implementar. Extraer componentes pequeños (`BulkBar`, `useCandidateSelection` si hace falta) para cumplir las 30 líneas.
- [ ] **Step 4:** misma orden → PASS; después `npm run lint && npm run typecheck && npm test`.
- [ ] **Step 5:** commit `feat(panel): aceptar o rechazar en bloque los proyectos propuestos, con la lista paginada`.

### Task A3: Playwright de la lista

**Files:**
- Create: `panel/e2e/primera-carga.spec.ts`

Respuestas fijas de la API con `page.route('**/intake-batches**', …)` como `openIntake` en `e2e/visual.spec.ts` (login y empresa reales de la demo; copiar su `openCompany`/login). Lote `READING`, 25 candidatos por decidir.

- [ ] **Step 1:** prueba `bulkAcceptOnThePagedCandidateList`: `Página 1 de 3`; marcar `Seleccionar todos (25 por decidir)`; `Crear 25`; confirmar; la petición `POST` interceptada lleva 25 decisiones. Y `candidateListIsAccessible`: `AxeBuilder` sin violaciones `critical` ni `serious` (mismo criterio que `listas.spec.ts`).
- [ ] **Step 2:** se ejecuta en la pila de la demo (`make demo`, o la parte de Playwright contra una pila ya levantada con `DEMO_STATE`, `DEMO_PANEL_URL`, `DEMO_API_URL`). Esperado: PASS.
- [ ] **Step 3:** commit `test(panel): Playwright de la lista de candidatos en bloque`.

## Rama B: `task/primera-carga-panel/medidor-avance` (worktree `odin/.worktrees/primera-carga-panel-medidor`)

### Task B1: recuentos `read` y `failed`

**Files:**
- Modify: `api/odin-domain/src/main/java/com/e2d/odin/domain/intake/IntakeCounts.java`, `api/odin-adapter-postgres/src/main/java/com/e2d/odin/adapter/postgres/PostgresDocumentRepository.java` (`intakeCounts`), `api/odin-application/src/test/java/com/e2d/odin/application/fake/InMemoryDocumentRepository.java`
- Test: `api/odin-adapter-postgres/src/test/java/com/e2d/odin/adapter/postgres/IntakeUploadIT.java`, `api/odin-application/src/test/java/com/e2d/odin/application/intake/IntakeUploadTest.java`

**Interfaces:**
- Produces: `record IntakeCounts(int uploaded, int reading, int pending, int awaitingReader, int read, int failed)`; `withoutReader()` conserva `read` y `failed`.

- [ ] **Step 1:** pruebas: en `IntakeUploadIT.countsUploadedAndStillReading` el esperado pasa a `new IntakeCounts(3, 2, 3, 1, 1, 0)` y se añade un documento `markFailed("x")` → `(4, 2, 4?, 1, 1, 1)` (ajustar `pending` a lo que dé `intake_pending`); `theHashLookupNeverCrossesCompanies` → `(0,0,0,0,0,0)`. En `IntakeUploadTest`, `readAndFailedMeanTheSameWithAndWithoutReader`: un `READY`, un `FAILED`, un `PENDING_READER` → con lector y sin él, `read() == 1` y `failed() == 1`.
- [ ] **Step 2:** `cd api && mvn -q -pl odin-application -am test -Dtest=IntakeUploadTest -Dsurefire.failIfNoSpecifiedTests=false` → FAIL (no compila).
- [ ] **Step 3:** SQL: `count(*) FILTER (WHERE withdrawn_at IS NULL AND status = 'READY') AS read`, ídem `'FAILED' AS failed`. Igual en el fake.
- [ ] **Step 4:** la orden del paso 2 → PASS; `mvn -q -pl odin-adapter-postgres -am verify -Dit.test=IntakeUploadIT` → PASS.
- [ ] **Step 5:** commit `feat(api): recuentos de leídos y fallidos del lote`.

### Task B2: estado del lector y aviso `READER_NOT_RESPONDING`

**Files:**
- Create: `api/odin-application/src/main/java/com/e2d/odin/application/document/ReaderAvailability.java`
- Modify: `ProcessDocumentsWithReader.java` (constructor y `processNext`), `IntakeWarning.java`, `GetIntakeBatch.java` (constructor y avisos), `odin-bootstrap/…/ReaderLaneConfiguration.java`, `odin-bootstrap/…/UseCaseConfiguration.java` (bean siempre, y `getIntakeBatch`), `odin-adapter-web/src/test/…/TestWiring.java`, todas las `new GetIntakeBatch(` de `IntakeUploadTest` y `CloseIntakeBatchTest`, `ProcessDocumentsWithReaderTest`
- Test: `ReaderAvailabilityTest.java` (nuevo), `ProcessDocumentsWithReaderTest.java`, `IntakeUploadTest.java`

**Interfaces:**
- Produces: `public class ReaderAvailability { public void record(boolean responding); public boolean notResponding(); }` con estado interno de tres valores (`UNKNOWN` al crear); `IntakeWarning.READER_NOT_RESPONDING`; `new GetIntakeBatch(IntakeRepository, DocumentRepository, InstallationSettings, IntakeSettings, ReaderAvailability)`; `new ProcessDocumentsWithReader(…, Clock, ReaderAvailability)`.

- [ ] **Step 1:** pruebas:
  - `ReaderAvailabilityTest`: recién creado `notResponding()` es `false`; tras `record(false)` es `true`; tras `record(true)` vuelve a `false`.
  - `ProcessDocumentsWithReaderTest`: con el lector no disponible, `processNext()` deja `notResponding()` en `true`; disponible, en `false`.
  - `IntakeUploadTest.warnsThatTheReaderDoesNotRespondOnlyWithScansWaiting`: lector configurado, `record(false)` y un `PENDING_READER` → avisos contienen `READER_NOT_RESPONDING`; sin escaneos esperando → no; sin lector configurado (`InstallationSettings("t", false)`) → no; estado sin saber → no.
- [ ] **Step 2:** `cd api && mvn -q -pl odin-application -am test` → FAIL (no compila).
- [ ] **Step 3:** implementar. `processNext`: `boolean available = reader.isAvailable(); availability.record(available); if (!available) return false;`. En `GetIntakeBatch`, el aviso va tras `NO_LOCAL_MODEL` y antes de `PROJECT_LIST_NOT_CONFIRMED`, con los recuentos ya calculados. El bean `ReaderAvailability` en `UseCaseConfiguration` (no condicional); `ReaderLaneConfiguration` lo recibe.
- [ ] **Step 4:** `mvn -q -pl odin-application,odin-bootstrap -am test` → PASS.
- [ ] **Step 5:** commit `feat(api): aviso de que el lector OCR no responde en la primera carga`.

### Task B3: la vista web, el contrato y los tipos

**Files:**
- Modify: `api/odin-adapter-web/src/main/java/com/e2d/odin/adapter/web/dto/Responses.java` (`IntakeBatchView`, `IntakeWarningView`), `api/openapi.json`, `panel/src/api/types.ts`, `mcp/src/api/types.ts`
- Test: `IntakeControllerTest.java`, `OpenApiContractIT`

**Interfaces:**
- Produces: JSON de `IntakeBatchView` con `read`, `failed` y `awaitingReader` (enteros, obligatorios). Mensaje exacto de `READER_NOT_RESPONDING`: `El lector OCR no responde: los escaneos esperan a que vuelva y se leerán entonces`. `@Schema` de la vista: añade `read: leídos; failed: no se pudieron leer; awaitingReader: escaneos que esperan al lector OCR (dentro de reading si hay lector)`.

- [ ] **Step 1:** en `IntakeControllerTest`, el lote recién subido lleva `$.read` 0, `$.failed` 0 y `$.awaitingReader` 0.
- [ ] **Step 2:** `mvn -q -pl odin-adapter-web -am test -Dtest=IntakeControllerTest -Dsurefire.failIfNoSpecifiedTests=false` → FAIL.
- [ ] **Step 3:** implementar; regenerar el contrato: `cd api && mvn -q -pl odin-bootstrap -am verify -Dit.test=OpenApiContractIT -Dodin.updateOpenApi=true -Dsurefire.skip=true` (o la orden equivalente que use el proyecto); después `cd panel && npm run generate:types` y `cd mcp && npm run generate:types`.
- [ ] **Step 4:** `make check-api` en verde (o, si tarda, los módulos tocados), `cd panel && npm run check:types`, `cd mcp && npm run check:types`.
- [ ] **Step 5:** commit `feat(api): la vista del lote enseña leídos, fallidos y escaneos que esperan al lector`.

### Task B4: el medidor en el panel y la puesta al día sola

**Files:**
- Create: `panel/src/components/IntakeProgress.tsx`
- Modify: `panel/src/components/IntakeSummary.tsx` (pinta `IntakeProgress` antes de «Recuentos»), `panel/src/pages/Intake.tsx` (`Batch`: sondeo), `panel/src/components/useLoad.ts` (borra el error al cargar bien)
- Test: `panel/src/pages/Intake.test.tsx` (fixture `batch()` con `read`, `failed`, `awaitingReader`), `panel/src/components/useLoad.test.ts` (nuevo)

**Interfaces:**
- Consumes: `S['IntakeBatchView']` con `read`, `failed`, `awaitingReader` (B3).
- Produces: `export function IntakeProgress({ batch }: { batch: S['IntakeBatchView'] })`; `export const REFRESH_MS = 10_000` en `Intake.tsx`.

Textos exactos: sección `Lectura`; `<progress value={read} max={uploaded} aria-label="Documentos leídos">`; `R de U documentos leídos`; `N escaneos esperan al lector OCR` (1: `1 escaneo espera al lector OCR`); `F no se pudieron leer` (1: `1 no se pudo leer`). Con `uploaded === 0`, la sección no se pinta.

- [ ] **Step 1:** pruebas:
  - `showsReadOverUploadedWithABar`: `uploaded 2964, read 2626, awaitingReader 338` → `2626 de 2964 documentos leídos`, `progressbar` con nombre `Documentos leídos` y `value` 2626, `338 escaneos esperan al lector OCR`.
  - `showsFailedApartOnlyWhenThereAreAny`.
  - `noBarWithoutDocuments`.
  - `refreshesTheBatchWhileReading` (`vi.useFakeTimers({ shouldAdvanceTime: true })`): lote `READING` → tras `REFRESH_MS` hay una segunda `GET …/b1`; `project-candidates` se pidió una sola vez.
  - `doesNotRefreshInReview`: `IN_REVIEW` → una sola `GET …/b1` tras `2 * REFRESH_MS`.
  - `stopsRefreshingOnUnmount`.
  - `aRefreshKeepsSelectionAndPage`: lote `READING`, 25 candidatos, página 2 y una casilla marcada; tras `REFRESH_MS` sigue `Página 2 de 3` y `1 seleccionados`. (Requiere la rama A unida a la feature; si B se hace antes, esta prueba se añade al unir.)
  - `useLoad` (`useLoad.test.ts`): `loadClearsTheErrorWhenALaterLoadSucceeds`.
  - Aviso: lote con `warnings: [{ code: 'READER_NOT_RESPONDING', message: '…' }]` → sale en «Avisos» (lo cubre `Warnings`; basta un caso).
- [ ] **Step 2:** `cd panel && npx vitest run src/pages/Intake.test.tsx src/components/useLoad.test.ts` → FAIL.
- [ ] **Step 3:** implementar. Sondeo en `Batch`: `useEffect` con `setInterval(batch.reload, REFRESH_MS)` si `state` es `OPEN` o `READING`; `clearInterval` al desmontar o al cambiar el estado.
- [ ] **Step 4:** misma orden → PASS; `npm run lint && npm run typecheck && npm test && npm run build`.
- [ ] **Step 5:** commit `feat(panel): medidor del avance de la lectura de la primera carga, puesto al día solo`.

### Task B5: Playwright del medidor

**Files:**
- Modify: `panel/e2e/primera-carga.spec.ts` (si A ya está en la feature) o créalo con el mismo montaje.

- [ ] **Step 1:** `readingMeterShowsProgressAndWaitingScans`: lote `READING` con `uploaded 2964, read 2626, awaitingReader 338` y aviso `READER_NOT_RESPONDING`; la barra, los textos y el aviso se ven; axe sin `critical` ni `serious`. `readingMeterRefreshesItself`: la ruta devuelve `read` 2626 y después 2700; en menos de 15 s se ve `2700 de 2964`.
- [ ] **Step 2:** contra la pila de la demo → PASS.
- [ ] **Step 3:** commit `test(panel): Playwright del medidor de la lectura`.

## Cierre (CTO)

- Unir A y B a `feature/primera-carga-panel` por PR, con la validación en verde.
- Pila desechable `odin-e36` con `~/OdinPruebaCliente/datos/Archivo Administraciones Ribera` (nunca `verdad`), lector en un puerto muerto; comprobar a mano el medidor, el aviso y crear en bloque los 94.
- `codegraph sync` y PR de la feature a `develop` (se mergea solo con el sí del propietario).
