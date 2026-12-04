package com.e2d.odin.application.port;

import com.e2d.odin.application.shared.RetryPause;
import com.e2d.odin.domain.document.Document;
import com.e2d.odin.domain.document.DocumentEntry;
import com.e2d.odin.domain.document.DocumentPage;
import com.e2d.odin.domain.document.DocumentRef;
import com.e2d.odin.domain.document.DocumentStatus;
import com.e2d.odin.domain.intake.IntakeBatchId;
import com.e2d.odin.domain.intake.IntakeCounts;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.CompanyScope;
import com.e2d.odin.domain.shared.DocumentId;
import com.e2d.odin.domain.shared.ProjectId;
import com.e2d.odin.domain.shared.UserId;
import com.e2d.odin.domain.shared.ProjectVisibility;
import com.e2d.odin.domain.topic.TopicId;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

public interface DocumentRepository {

    void save(Document document);

    void replacePages(DocumentId id, List<DocumentPage> pages);

    Optional<Document> findById(CompanyScope scope, ProjectVisibility visibility, DocumentId id);

    Optional<DocumentEntry> findEntry(CompanyScope scope, ProjectVisibility visibility, DocumentId id);

    /** Como {@link #findEntry}, pero también encuentra los retirados: solo para retirarlos y recuperarlos. */
    Optional<DocumentEntry> findEntryIncludingWithdrawn(CompanyScope scope, ProjectVisibility visibility,
            DocumentId id);

    /** Escribe solo la retirada del documento. Al recuperar, si hay otro igual sin retirar en su proyecto, 409. */
    void markWithdrawal(Document document);

    /**
     * La lista del administrador: con {@code withdrawn}, solo los retirados; con {@code titleQuery}, solo los que lo
     * contienen en el título, sin mayúsculas ni acentos y con {@code %} y {@code _} como texto.
     */
    List<DocumentEntry> search(CompanyScope scope, ProjectVisibility visibility, boolean withdrawn,
            Optional<String> titleQuery, int offset, int limit);

    /** Cuántos documentos devuelve {@link #search} sin paginar. */
    int count(CompanyScope scope, ProjectVisibility visibility, boolean withdrawn, Optional<String> titleQuery);

    /** Pone la marca de sustituido con su propia orden: {@link #save} no la escribe ni la borra. */
    void markSuperseded(CompanyId companyId, DocumentId id, DocumentId replacementId, Instant at);

    /**
     * Ejecuta el trabajo con los dos documentos bloqueados hasta el final, en la misma transacción y en un orden fijo
     * (por identificador), para que dos marcas cruzadas no se pisen ni se bloqueen entre sí.
     */
    <T> T withDocumentsLocked(CompanyId companyId, DocumentId first, DocumentId second, Supplier<T> work);

    void clearSuperseded(CompanyId companyId, DocumentId id);

    /** Marca o desmarca la ficha de caso de todos los documentos de la empresa en una transacción; si falta alguno, 404 y no cambia ninguno. */
    int markCaseDocuments(CompanyId companyId, Set<DocumentId> documentIds, boolean caseDocument);

    /** Si el mismo fichero está varias veces en la empresa, el más antiguo. */
    Optional<Document> findBySha256(CompanyId companyId, String sha256);

    /** Busca solo en ese proyecto y entre los documentos sin proyecto; si hay varios, el más antiguo. */
    Optional<Document> findBySha256InProject(CompanyId companyId, Optional<ProjectId> projectId, String sha256);

    /**
     * Para la primera carga, el más antiguo de la empresa sin contar lo retirado, o, si no hay, el retirado dentro de
     * ese lote. Ve también lo pendiente.
     */
    Optional<Document> findBySha256ForIntake(CompanyId companyId, IntakeBatchId batchId, String sha256);

    /** De esas huellas, las que {@link #findBySha256ForIntake} encontraría: ya están en la empresa o se retiraron en el lote. */
    Set<String> existingSha256ForIntake(CompanyId companyId, IntakeBatchId batchId, Collection<String> sha256s);

    /** Recuentos de los documentos del lote: subidos (sin retirar) y los que aún no se han leído. */
    IntakeCounts intakeCounts(CompanyId companyId, IntakeBatchId batchId);

    /**
     * Una tanda de los documentos ya leídos y sin retirar del lote, pendientes o no, con su texto (páginas unidas): los
     * {@code limit} siguientes a {@code afterSeq} por orden de llegada.
     */
    List<IntakeDocument> intakeTexts(CompanyId companyId, IntakeBatchId batchId, long afterSeq, int limit);

    /**
     * Una tanda de los documentos READY, sin retirar y aún pendientes del lote, con su texto, solo por la ruta de la
     * clasificación: los {@code limit} siguientes a {@code afterSeq} por orden de llegada.
     */
    List<IntakeDocument> intakeReadyDocuments(CompanyId companyId, IntakeBatchId batchId, long afterSeq, int limit);

    /**
     * Los de esa lista que son documentos READY y sin retirar del lote, pendientes o ya colocados, por orden de llegada:
     * un escaneo tardío se compara también con un original ya confirmado.
     */
    List<IntakeDocument> intakeReadyDocuments(CompanyId companyId, IntakeBatchId batchId, Collection<DocumentId> ids);

    /**
     * Una tanda de los documentos tardíos del lote (encargo 39): READY, sin retirar, pendientes y sin la fila de la
     * clasificación, con su texto. Son los escaneos leídos después de clasificar o un documento reintentado.
     */
    List<IntakeDocument> intakeLateDocuments(CompanyId companyId, IntakeBatchId batchId, long afterSeq, int limit);

    /** Cuántos documentos tardíos tiene el lote: los que {@link #intakeLateDocuments} acabaría devolviendo. */
    int intakeLateCount(CompanyId companyId, IntakeBatchId batchId);

    /**
     * Una tanda de los documentos ya colocados del lote sin la fila de la clasificación (encargo 39): READY, sin retirar
     * y no pendientes, con su texto. Son los de un lote clasificado antes de que hubiera filas (V37).
     */
    List<IntakeDocument> intakePlacedWithoutRow(CompanyId companyId, IntakeBatchId batchId, long afterSeq, int limit);

    /** Los documentos del lote aún pendientes y sin retirar, en cualquier estado (también los que fallaron al leerse). */
    List<Document> intakePendingDocuments(CompanyId companyId, IntakeBatchId batchId);

    /** Los títulos de los documentos del lote, retirados y pendientes incluidos: la bandeja los muestra junto a cada propuesta. */
    java.util.Map<DocumentId, String> intakeTitles(CompanyId companyId, IntakeBatchId batchId);

    /** Los títulos de esos documentos que son de la empresa (retirados y pendientes incluidos); los de otra empresa no salen. */
    java.util.Map<DocumentId, String> titlesOf(CompanyId companyId, java.util.Collection<DocumentId> ids);

    /**
     * Saca un documento pendiente de lo pendiente (D1): lo deja en ese proyecto, o sin proyecto, y visible para quien lo
     * ve. Si ya está confirmado o retirado, o hay otro igual y visible en ese proyecto, 409 y no cambia nada.
     */
    void confirmIntake(CompanyId companyId, DocumentId id, Optional<ProjectId> projectId, UserId by, Instant at);

    /** Pone {@code scan_of}: el documento es el escaneo del original (D3). Solo sobre documentos visibles, no pendientes. */
    void markScanOf(CompanyId companyId, DocumentId scanId, DocumentId originalId);

    /** Deja {@code scan_of} a NULL: el escaneo vuelve a salir en listas y búsquedas. 404 si no existe en la empresa. */
    void clearScanOf(CompanyId companyId, DocumentId scanId);

    /**
     * Los escaneos enlazados a cada uno de esos originales, solo los visibles para quien mira (ni retirados ni
     * pendientes ni de un proyecto que no ve) y, con {@code status}, solo en ese estado. Una consulta para todos.
     */
    java.util.Map<DocumentId, List<DocumentRef>> scanCopiesOf(CompanyScope scope, ProjectVisibility visibility,
            Optional<DocumentStatus> status, Collection<DocumentId> originals);

    /** Id y título de esos documentos, solo de los visibles para quien mira. */
    java.util.Map<DocumentId, DocumentRef> refsOf(CompanyScope scope, ProjectVisibility visibility,
            Collection<DocumentId> ids);

    /** Si algún documento de la empresa, sin retirar, espera al lector OCR o lo está pasando. */
    boolean readerQueueBusy(CompanyId companyId);

    /**
     * Con {@code topicId}, solo los documentos que tienen ese tema {@code ACTIVE}. Con {@code caseDocument}, solo los
     * que tienen esa marca de ficha de caso.
     */
    List<DocumentEntry> list(CompanyScope scope, ProjectVisibility visibility, Optional<ProjectId> projectId,
            Optional<TopicId> topicId, Optional<Boolean> caseDocument, Optional<DocumentStatus> status, int offset,
            int limit);

    default List<DocumentEntry> list(CompanyScope scope, ProjectVisibility visibility, Optional<ProjectId> projectId,
            Optional<TopicId> topicId, Optional<DocumentStatus> status, int offset, int limit) {
        return list(scope, visibility, projectId, topicId, Optional.empty(), status, offset, limit);
    }

    default List<DocumentEntry> list(CompanyScope scope, ProjectVisibility visibility, Optional<ProjectId> projectId,
            Optional<DocumentStatus> status, int offset, int limit) {
        return list(scope, visibility, projectId, Optional.empty(), Optional.empty(), status, offset, limit);
    }

    Optional<DocumentPage> findPage(CompanyScope scope, ProjectVisibility visibility, DocumentId id, int pageNumber);

    Optional<Document> claimNextForProcessing(Instant now, Duration staleAfter);

    /** Toma el siguiente documento del carril del lector (en espera, respetando la pausa, o con la lectura caducada) y lo pasa a lectura. */
    Optional<Document> claimNextForReader(Instant now, Duration staleAfter, RetryPause pause);
}
