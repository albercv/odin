# Clasificación de la primera carga sólida — plan (encargo 37)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** que la clasificación de la primera carga no muera en silencio y que su memoria no crezca con el archivo, con las mismas propuestas.

**Architecture:** hexagonal, como el resto de Odín. Las reglas (tejas, firmas, parejas, juicio de duplicados) en el dominio (`DuplicateFinder`, `TextSimilarity`). El recorrido por tandas, el fallo y el progreso en la aplicación (`ClassifyIntake`, `ClassificationProgress`, `RetryIntakeClassification`). Postgres, web y panel como adaptadores.

**Tech Stack:** Java 21 y Spring Boot, Postgres con Flyway, React y TypeScript (panel).

**Spec:** `docs/superpowers/specs/2026-12-03-clasificacion-solida-design.md`

## Global Constraints

- **Mismas propuestas:** las reglas de propuesta y D-129 no cambian. Las propuestas son las mismas con cualquier tamaño de tanda.
- **Migración:** `V36__intake_classification_failure.sql`. V35 es de OAuth, en otra feature.
- **Métodos:** 30 líneas como máximo (Checkstyle). Nombres en inglés y mensajes al usuario en español.
- **Contrato:** `api/openapi.json` y los `types.ts` se regeneran (`OpenApiContractIT -Dodin.updateOpenApi=true`, `npm run generate:types` en `panel/` y `mcp/`). No se editan a mano.
- **Ramas:** cada tarea en `task/clasificacion-solida/<tarea>`, unida a `feature/clasificacion-solida` por PR. Sin atribución a Claude.

## Review Focus

1. **Lote sin ningún proyecto confirmado:** todo cae en el grupo `""` de duplicados. Con `-Xmx1g` debe terminar (tarea 3).
2. **Reinicio de la API a mitad de clasificación:** el lote queda `INTERRUPTED` y visible, y no se reclasifica en bucle (tarea 2, `aStartedMarkFromAPreviousPassMarksTheBatchInterrupted`).
3. **Documento sin texto, o con una sola palabra:** tejas `{""}`. La firma y el Jaccard son los de antes (tarea 1, golden).
4. **Fallo al guardar el propio fallo:** la base caída o un OOM otra vez. Se registra igual y la siguiente pasada lo marca `INTERRUPTED` (tarea 2).
5. **Dos documentos con el mismo número de póliza propio:** gana el último por `seq`, como hoy. El orden de las tandas no lo cambia (tarea 1, prueba por tamaños de tanda).

---

### Task 1: tandas y duplicados sin conjuntos de `String` (`task/clasificacion-solida/memoria-acotada`)

**Files:**
- Modify: `api/odin-domain/src/main/java/com/e2d/odin/domain/intake/TextSimilarity.java`, `DuplicateFinder.java`
- Modify: `api/odin-application/src/main/java/com/e2d/odin/application/port/IntakeDocument.java`, `DocumentRepository.java`, `intake/ClassifyIntake.java` (se parte en `ClassifyIntake` y clases del paquete si pasa de 30 líneas por método)
- Modify: `api/odin-adapter-postgres/.../PostgresDocumentRepository.java`, `api/odin-application/src/test/.../fake/InMemoryDocumentRepository.java`, `api/odin-bootstrap/.../UseCaseConfiguration.java`
- Test: `DuplicateFinderTest`, `IntakeDuplicatesBatteryTest` (+ `intake-battery-duplicates/expected.tsv`), `TextSimilarityTest`, `ClassifyIntakeTest`, nuevo `ClassifyIntakePagingTest`, `IntakeSecurityIT` o el IT de documentos

**Interfaces:**
- **Produce, en `TextSimilarity`:**
  - `static long[] shingleHashes(String norm, int k)`: los `hash64` de las tejas, ordenados y sin repetir;
  - `static long[] minHash(long[] shingleHashes)`;
  - `static double jaccard(long[] a, long[] b)`, sobre arrays ordenados; los dos vacíos dan 1,0.
  - `shingles(String,int)` y `minHash(Set<String>)` se quitan si nadie los usa en producción.
- **Produce, en `DuplicateFinder`:**
  - `record Signature(String id, boolean scan, long[] minHash, Optional<String> ownId, Optional<String> replaced)` y `static Signature sign(String id, boolean scan, String text)`;
  - `static List<IdPair> pairs(List<Signature> sameProject)`: LSH y citas, ordenadas;
  - `static Prepared prepare(Candidate c)`: tejas en `long[]`, literales, tipo, póliza propia, sustituida, fragmento de «sustituye» y primera línea, sin el texto;
  - `static Optional<Duplicate> judge(Prepared a, Prepared b)`;
  - `find(List<Candidate>)` se queda, compuesto con lo anterior.
- **Produce, en `IntakeDocument`:** `record IntakeDocument(DocumentId id, long seq, Optional<String> path, String text, boolean scan)`.
- **Produce, en `DocumentRepository`:** `intakeReadyDocuments(CompanyId, IntakeBatchId, long afterSeq, int limit)`, por orden de `seq`, y `intakeReadyDocuments(CompanyId, IntakeBatchId, Collection<DocumentId> ids)`. Sustituyen a la versión sin tandas.
- **Produce, en `ClassifyIntake`:** un parámetro `int pageSize` en el constructor; la configuración pasa 100.

- [ ] **Paso 1:** prueba golden con el código actual. `IntakeDuplicatesBatteryTest.theResultMatchesTheRecordedOutput` compara `find(docs)` con `expected.tsv`, generado una vez con el código de hoy. Pasa en verde. Commit `test: salida actual de los duplicados de la batería como referencia`.
- [ ] **Paso 2:** pruebas de `TextSimilarity` con long:
  - `shingleHashesAreSortedDistinctAndOnePerShingle`;
  - `minHashOfHashesIsDeterministicAndHas64Values`;
  - `jaccardOfSortedHashesCountsCommonValues` ({1,2} y {2,3} dan 1/3; vacíos dan 1,0).
  Implementar y ejecutar `mvn -o -q -pl odin-domain test`.
- [ ] **Paso 3:** `DuplicateFinder` con `sign`, `pairs`, `prepare` y `judge`. `find` compone. Las pruebas del dominio, golden incluida, en verde. Commit.
- [ ] **Paso 4:** puertos por tandas.
  - Prueba del adaptador Postgres: `intakeReadyDocumentsComeInSeqPagesAndById` (tres documentos; la página `afterSeq=0, limit=2` trae dos; la siguiente, uno; por ids trae solo esos).
  - Implementar en Postgres y en el falso. Commit.
- [ ] **Paso 5:** `ClassifyIntakePagingTest.theProposalsAreTheSameWithAnyPageSize`. Un lote con proyecto alto, ambiguo, sin proyecto, ficha y documento que la cita, escaneo de un original, versión que sustituye y dos documentos con el mismo número propio. Las propuestas, comparadas como conjunto de claves (documento, tipo, destinos, confianza, fuente, cita), son iguales con `pageSize` 1, 2, 3 y 100.
- [ ] **Paso 6:** `ClassifyIntakePagingTest.theRepositoryNeverReturnsMoreThanAPageOfTexts`. El falso cuenta el máximo de textos por llamada: es `pageSize` (y 2 en las parejas si `pageSize` es 1).
- [ ] **Paso 7:** reescribir `classify` en tres pasadas: propuestas, enlaces de caso y duplicados por tandas de parejas. Se guarda por tanda con `saveClassification`, y un `Set<String>` de claves evita repetir propuestas. `ClassifyIntakeTest` entero y las pruebas nuevas en verde: `mvn -o -q -pl odin-domain,odin-application test`. Commit.
- [ ] **Paso 8:** `UseCaseConfiguration` con `pageSize` 100. `mvn -o verify` del API. PR a la feature.

### Task 2: fallo visible, reintento y progreso (`task/clasificacion-solida/fallo-visible`)

**Files:**
- Create: `api/odin-adapter-postgres/src/main/resources/db/migration/V36__intake_classification_failure.sql`
- Create: `api/odin-domain/.../intake/ClassificationFailure.java` (`record ClassificationFailure(ClassificationFailureKind kind, Instant at)`) y `ClassificationFailureKind` (`OUT_OF_MEMORY`, `INTERRUPTED`, `ERROR`)
- Create: `api/odin-application/.../intake/ClassificationProgress.java`, `RetryIntakeClassification.java`, `IntakeClassificationFailed.java` (RuntimeException con el lote)
- Modify: `IntakeBatch`, `PostgresIntakeRepository`, el falso `InMemoryIntakeRepository`, `ClassifyIntake`, `IntakeClassificationScheduler`, `IntakeBatchView` (aplicación), `GetIntakeBatch`, `Responses.IntakeBatchView`, `IntakeController`, `UseCaseConfiguration`, `TestWiring`, `AuditAction` (`INTAKE_CLASSIFICATION_RETRIED`), `openapi.json`, los `types.ts`
- Panel: nuevo `panel/src/components/IntakeClassification.tsx` (progreso, fallo y «Reintentar»), en `pages/Intake.tsx` junto a `IntakeProgress`

**Interfaces:**
- **Produce, en `IntakeBatch`:** `Optional<Instant> classificationStartedAt`, `Optional<ClassificationFailure> classificationFailure`, y los métodos:
  - `startClassification(Instant)` (solo en `READING` y sin fallo);
  - `failClassification(ClassificationFailureKind, Instant)` (solo en `READING`; borra la marca de inicio);
  - `retryClassification()` (solo con fallo);
  - `classificationFailed()`.
  `finishReading()` borra la marca de inicio.
- **Produce, `ClassificationProgress`:**
  - `start(IntakeBatchId)`, `advance(IntakeBatchId, Stage, int done, int total)`, `finish(IntakeBatchId)` y `Optional<Step> current(IntakeBatchId)`;
  - `record Step(Stage stage, int done, int total)` y `enum Stage { PROPOSALS, CASE_LINKS, DUPLICATES }`.
- **Produce, en `Responses.IntakeBatchView`:** `classificationStage`, `classificationDone`, `classificationTotal`, `classificationFailure` y `classificationFailedAt`, todos `@Nullable`.
- **Produce, endpoint:** `POST /v1/companies/{companyId}/intake/batches/{batchId}/classification/retry`, que devuelve `IntakeBatchView`. 409 si no hay fallo y 403 si no es administrador.

- [ ] **Paso 1:** pruebas del dominio en `IntakeBatchTest`:
  - `aFailedClassificationKeepsReadingAndRemembersKindAndTime`;
  - `retryClearsTheFailure`;
  - `retryWithoutFailureIsAConflict`;
  - `finishReadingClearsTheStartedMark`.
  Implementar.
- [ ] **Paso 2:** migración V36:
  - tres columnas nulas;
  - `CHECK (classification_failure IN ('OUT_OF_MEMORY','INTERRUPTED','ERROR'))` y `CHECK ((classification_failed_at IS NULL) = (classification_failure IS NULL))`.
  Prueba Postgres: `aClassificationFailureSurvivesSaveAndFind`. Implementar el guardado y la lectura.
- [ ] **Paso 3:** pruebas de `ClassifyIntakeTest`:
  - `anErrorWhileClassifyingMarksTheBatchFailedAndIsRethrownWithItsId`: el modelo lanza `OutOfMemoryError`, el lote queda `OUT_OF_MEMORY` y se lanza `IntakeClassificationFailed`;
  - `aFailedBatchIsNotClassifiedAgainUntilRetried`;
  - `aFailureInOneBatchDoesNotKeepAnotherCompanyFromBeingClassifiedNextPass`;
  - `aStartedMarkFromAPreviousPassMarksTheBatchInterrupted`;
  - `progressGoesThroughTheThreeStagesAndIsGoneWhenFinished`.
  Implementar.
- [ ] **Paso 4:** `IntakeClassificationSchedulerTest.anErrorIsLoggedAndTheNextRunStillClassifies`. La primera llamada lanza `OutOfMemoryError`; `run()` no lanza; la segunda llamada se hace. Implementar con `catch (Throwable e)`.
- [ ] **Paso 5:** `RetryIntakeClassificationTest`: el administrador reintenta, se audita, y el trabajador recibe 403. Pruebas web en `IntakeControllerTest`. Vista: `GetIntakeBatch` pasa el progreso y el fallo. Regenerar `openapi.json` y los tipos.
- [ ] **Paso 6:** panel.
  - Prueba Vitest `IntakeClassification.test.tsx`:
    - progreso: «Propuestas: 120 de 2.626 documentos»;
    - fallo `OUT_OF_MEMORY`: «La clasificación se detuvo: la API se quedó sin memoria»;
    - `INTERRUPTED`: «La clasificación se interrumpió»;
    - «Reintentar» llama al endpoint y recarga.
  - Implementar y ejecutar `npm test` y `npm run lint` en `panel/`.
- [ ] **Paso 7:** `make check` en verde. PR a la feature.

### Task 3: medición y requisitos (`task/clasificacion-solida/medicion`)

- [ ] Pila desechable `odin-e37` con el archivo ficticio (`datos/Archivo Administraciones Ribera`, nunca `verdad`), sin lector.
  - Sobre la misma copia de la base:
    - código viejo con `-Xmx2g` frente a nuevo con `-Xmx1g`;
    - comparación de propuestas y tipos; cualquier diferencia, explicada.
  - Memoria (GC log, máximo vivo tras GC) y tiempo con 1.000, 2.000 y unos 3.000 documentos, y con `datos-desordenados`.
  - Peor caso: todo rechazado, ningún proyecto, con `-Xmx1g`.
- [ ] Anotar las cifras en los requisitos de instalación de Odín.
- [ ] `codegraph sync`, PR de la feature a `develop`, sin unir. En el cuerpo: depende de #49 y, por V35, de #51.
