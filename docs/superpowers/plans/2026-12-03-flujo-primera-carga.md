# Flujo de la primera carga (encargo 39): plan de implementación

> **Para agentes:** SUB-SKILL: superpowers:subagent-driven-development o superpowers:executing-plans. Pasos con casillas (`- [ ]`).

**Objetivo:** clasificar lo que tiene texto sin esperar a los escaneos, clasificar después cada escaneo que se lea sin repasar el lote entero, y arreglar tres molestias del flujo (H5).

**Arquitectura:**
- La primera pasada deja de cada documento una fila sin texto (V37, `intake_classified_document`). La fila es la marca de «ya clasificado» y lo que la pasada tardía necesita de los demás.
- Con la lista terminada, los escaneos sin texto no cuentan como leyéndose. No hace falta estado nuevo en el lote.

**Pila:** Java 21, Spring Boot, Flyway (V37), React+TS y Python (`deploy/instalacion`).

**Spec:** `docs/superpowers/specs/2026-12-03-flujo-primera-carga-design.md`

## Restricciones globales

- Feature `feature/flujo-primera-carga`, que sale de `feature/clasificacion-solida` (encargo 37). Ramas `task/flujo-primera-carga/<tarea>`, unidas por PR.
- Migración **V37**: V35 es OAuth y V36 el encargo 37.
- No cambian las reglas de propuesta (`ProjectRules`, `CaseFileRules`, `DuplicateFinder.judge`) ni D-129.
- Mensajes en español e identificadores en inglés.
- Métodos de 30 líneas como máximo (Checkstyle).
- Sin atribución a Claude.
- `openapi.json` y `types.ts` se regeneran y nunca se editan a mano.

## Review Focus

1. **Escaneo cuyo original ya está colocado:** sigue saliendo SAME_AS_SCAN. Los textos por id incluyen los documentos colocados.
2. **Documento sin ninguna propuesta en la primera pasada:** tiene fila y no se reclasifica en cada pasada.
3. **Con modelo local y la cola del lector ocupada:**
   - un lote con escaneos pendientes se clasifica solo con reglas;
   - uno sin escaneos pendientes espera, como hoy.
4. **Una pasada tardía que falla:** el lote en revisión queda marcado y visible, con «Reintentar», sin repetirse en bucle. Un fallo en `closeIfDone` después de una pasada completa no marca nada (arreglo del 37).
5. **Ficha de caso que llega tarde:** enlaza los documentos aún pendientes de su proyecto que la citan; los ya colocados no reciben propuestas.

---

### Tarea 1: API (`task/flujo-primera-carga/pasada-tardia`)

**V37: `V37__intake_classified_document.sql`.**
- Tabla `intake_classified_document`:
  - `document_id` uuid PK con FK a `document`. Mismo trato de borrado que `intake_proposal`.
  - `company_id` y `intake_batch_id`, con FK.
  - `project_group text NULL`: el UUID del proyecto propuesto único, `''` si no tiene ninguna propuesta de proyecto y NULL si es ambiguo.
  - `case_number text NULL`, `scan boolean NOT NULL`.
  - `min_hash bytea NULL`, con `CHECK (min_hash IS NULL OR octet_length(min_hash) = 512)`.
  - `own_policy text NULL`, `replaced_policy text NULL`.
- RLS y GRANT (SELECT e INSERT a `odin_app`) como `intake_proposal` en V26.
- Comentario breve en español.

**Dominio y puertos.**
- `IntakeBatch`:
  - `startClassification`/`failClassification` valen en `READING` y en `IN_REVIEW`;
  - nuevo `endClassification()`, que deja `ClassificationStatus.NONE` sin cambiar de estado. Lo usa la pasada tardía al terminar.
- `record ClassifiedDocument(DocumentId id, Optional<String> group, Optional<String> caseNumber, boolean scan, Optional<DuplicateFinder.Signature> signature, boolean pending)`. `pending` solo vale al leer.
- `IntakeRepository`:
  - `saveClassification(company, batch, types, proposalGroups, List<ClassifiedDocument> classified)`: todo en una transacción, con `ON CONFLICT (document_id) DO NOTHING`;
  - `List<ClassifiedDocument> classifiedGroup(company, batch, String group)`:
    - en orden de `d.seq`, sin retirados;
    - el grupo efectivo es el `project_id` del documento si ya no está pendiente y lo tiene; si no, `project_group`;
    - las filas con grupo NULL no salen.
- `DocumentRepository`:
  - `intakeLateDocuments(company, batch, long afterSeq, int limit)`: READY, pendientes, sin retirar y sin fila;
  - `intakeReadyDocuments(company, batch, ids)` deja de filtrar `intake_pending`. Su único uso es `ClassifyIntake`.
- `IntakeCounts`: `awaiting_reader` cuenta `PENDING_READER` y `READER_PROCESSING`.
- `IntakeBatches.counts(documents, installation, IntakeBatch batch)`:
  - aplica `withoutReader()` si no hay lector o si `batch.projectListClosed()`;
  - hay que cambiar sus tres llamadores.

**`CloseProjectList.execute(actor, company, batch, boolean withoutScans)`.**
- Con `withoutScans`, la comprobación de «leyendo» usa `counts.withoutReader()`.
- Se audita igual, con `.with("withoutScans", true)`.
- Endpoint: `@RequestParam(defaultValue = "false") boolean withoutScans` en `project-list/close`.

**`ClassifyIntake`.**
- **Fila de cada documento:** `remember` añade la fila de todos, ambiguos incluidos, a `run.classified`. `save` la guarda con lo demás de la tanda; ya no se salta la llamada si solo hay filas.
- **Modelo:**
  - si `proposer` existe y `readerBusy`: si el lote tiene escaneos pendientes (`counts.awaitingReader() > 0`), `modelAllowed = false`; si no, se espera, como hoy;
  - en la pasada tardía, nunca se espera.
- **`execute()`:**
  - lote con fallo: se salta;
  - con marca de inicio: INTERRUPTED;
  - en `READING`: `classifyOrFail(classify)`;
  - en `IN_REVIEW`: `classifyOrFail(classifyLate)` y luego `closeIfDone`, como antes.
- **`markFailed`:** marca si el lote guardado está en `READING`, o en `IN_REVIEW` con marca de inicio.
- **`classifyLate(batch)`:**
  - **Sin documentos tardíos** (`intakeLateDocuments(…, 0, 1)` vacío): no hace nada ni escribe.
  - **Si los hay:**
    - `startClassification`;
    - pasada 1 por tandas sobre los tardíos: `proposeFor`, `remember` y `save`. Apunta sus ids y grupos.
  - **Enlaces de caso:**
    - cada tardío con proyecto contra las fichas de su grupo (`classifiedGroup` con `caseNumber`). Sus textos se cargan por id, en tandas de `pageSize`;
    - cada ficha tardía contra los documentos pendientes de su grupo, también cargados por id;
    - CASE_LINK solo sobre documentos pendientes.
  - **Duplicados:**
    - en cada grupo con un tardío (no NULL), las firmas de `classifiedGroup`, en orden;
    - `DuplicateFinder.pairs`, quedándose con las parejas que tienen un tardío;
    - `prepare` por ids, incluidos los colocados;
    - `judge`: solo se guardan los duplicados cuyo `documentId` está pendiente.
  - **Al terminar:** `endClassification()`.
  - Progreso con las mismas etapas.

**Pruebas primero** (nuevo `ClassifyIntakeLateTest` y ampliar las existentes):
- `theFirstPassLeavesARowForEveryDocumentAmbiguousOnesIncluded`
- `aScanReadAfterClassifyingGetsItsProposalsReadingOnlyItAndItsPairs`: un contador de ids leídos en el falso. Solo el tardío y sus parejas, nunca el lote entero.
- `aLateScanWhoseOriginalIsAlreadyPlacedIsProposedSameAsScan`: original confirmado con `intake_pending=false` y proyecto.
- `aDocumentWithNoProposalsIsNotClassifiedAgain`: segunda pasada sin escrituras.
- `aLateCaseCardLinksPendingDocumentsThatCiteItButNotPlacedOnes`
- `aLateDocumentCitingACaseLinksToTheCardOfItsProject`
- `aFailingLatePassMarksTheInReviewBatchFailedAndRetryClassifiesIt`
- `aStartedMarkInReviewMarksItInterrupted`
- `withScansPendingAndTheReaderQueueBusyTheBatchIsClassifiedWithRulesOnly` y `withoutScansPendingItStillWaits`, con proposer.
- `closingTheListWithoutScansIgnoresScansButNotOtherReading`; sin `withoutScans`, 409 como hoy.
- `countsTreatScansAsNotReadingOnceTheListIsClosed`
- IT de Postgres:
  - la fila se guarda y se lee;
  - el grupo efectivo de un documento colocado;
  - `intakeLateDocuments`;
  - RLS: otra empresa no ve las filas;
  - `awaitingReader` con `READER_PROCESSING`.
- Web: `withoutScans=true` llega al caso de uso.
- Regenerar contrato y tipos si cambia `openapi.json` (el parámetro nuevo).

### Tarea 2: panel (`task/flujo-primera-carga/panel`)

- **Botón** en la tarjeta de la lista de proyectos, junto a «Lista terminada»:
  - sale con el lote en lectura, la lista sin terminar, lector configurado (`me.scannedDocumentsSupported`), `reading > 0` y `reading === awaitingReader`;
  - texto «Clasificar sin esperar a los escaneos», con la explicación «Se clasifica lo que ya tiene texto. Los N escaneos se clasificarán cuando el lector los lea.»;
  - llama a `intake.closeList(companyId, batchId, { withoutScans: true })`.
- **Aviso** «Quedan N escaneos por leer: se clasificarán cuando el lector los lea.»: lista terminada (en lectura o en revisión) y `awaitingReader > 0`.
- **`IntakeClassification`** sale también en revisión.
- **`IntakeUnplaced`** en lectura: «Aún no hay propuestas: el lote se clasifica cuando termines la lista de proyectos y acabe la lectura. Hasta entonces salen aquí todos los documentos.»
- Pruebas Vitest de las cuatro cosas.

### Tarea 3: arreglos (`task/flujo-primera-carga/arreglos`)

- **`Responses.OpenIntakeBatches`** (GET de la lista) añade `warnings`: NO_READER y NO_LOCAL_MODEL, los de la instalación. Hay que regenerar contrato y tipos.
- **`primera_carga.py`:**
  - `abrir_lote` pasa a `elegir_lote`, que devuelve el lote abierto o None;
  - los avisos salen del lote reutilizado o de la lista;
  - el `POST` del lote va después del «sí».
  - Pruebas en `test_primera_carga.py`: `con_n_no_se_crea_ningun_lote` y `los_avisos_salen_sin_crear_el_lote`.
- **`FallbackFontLogFilter`** (TurboFilter de logback en `odin-bootstrap`):
  - deja pasar la primera vez cada mensaje distinto que empieza por «Using fallback font» y corta sus repeticiones;
  - guarda como mucho 1.000 mensajes distintos;
  - no toca ningún otro mensaje ni nivel.
  - `logback-spring.xml` incluye `org/springframework/boot/logging/logback/base.xml` y el filtro.
  - Prueba unitaria del filtro.

### Tarea 4: prueba en pila desechable

- Archivo ficticio, con `ODIN_READER_URL` apuntando a un lector apagado.
- Terminar la lista sin esperar: se clasifica lo que tiene texto y el panel dice cuántos escaneos quedan.
- Encender un lector de prueba: los escaneos se leen, se clasifican y aparecen sus propuestas (SAME_AS_SCAN incluido).
- Contar las líneas «Using fallback font» del registro.
- Bajar la pila.
