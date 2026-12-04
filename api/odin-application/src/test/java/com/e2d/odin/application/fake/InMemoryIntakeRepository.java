package com.e2d.odin.application.fake;

import com.e2d.odin.application.port.ClassifiedDocument;
import com.e2d.odin.application.port.IntakeRepository;
import com.e2d.odin.domain.document.Document;
import com.e2d.odin.domain.intake.IntakeBatch;
import com.e2d.odin.domain.intake.IntakeBatchId;
import com.e2d.odin.domain.intake.IntakeProposal;
import com.e2d.odin.domain.intake.IntakeState;
import com.e2d.odin.domain.intake.ProjectCandidate;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.ConflictException;
import com.e2d.odin.domain.shared.DocumentId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public class InMemoryIntakeRepository implements IntakeRepository {

    private final Map<IntakeBatchId, IntakeBatch> batches = new LinkedHashMap<>();
    private final Map<String, ProjectCandidate> candidates = new LinkedHashMap<>();
    private final Map<UUID, IntakeProposal> proposals = new LinkedHashMap<>();
    private final Map<DocumentId, ClassifiedDocument> classified = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<DocumentId, IntakeBatchId> classifiedIn = new java.util.concurrent.ConcurrentHashMap<>();
    private InMemoryDocumentRepository documents;

    public InMemoryIntakeRepository() {
    }

    /** Con los documentos, como el JOIN de la base: las filas de la clasificación ven su estado y los tardíos, las filas. */
    public InMemoryIntakeRepository(InMemoryDocumentRepository documents) {
        this.documents = documents;
        documents.useClassified(classified::containsKey);
    }

    @Override
    public synchronized void save(IntakeBatch batch) {
        boolean active = batch.state() == IntakeState.OPEN || batch.state() == IntakeState.READING;
        if (active && batches.values().stream().anyMatch(b -> !b.id().equals(batch.id())
                && b.companyId().equals(batch.companyId()) && (b.state() == IntakeState.OPEN || b.state() == IntakeState.READING))) {
            throw new ConflictException("Ya existe un registro con esos datos");
        }
        batches.put(batch.id(), batch);
    }

    @Override
    public synchronized void countFile(CompanyId companyId, IntakeBatchId id, boolean discarded) {
        IntakeBatch b = batches.get(id);
        batches.put(id, new IntakeBatch(b.id(), b.companyId(), b.startedBy(), b.channel(), b.state(), b.createdAt(),
                b.closedAt(), b.closedBy(), b.alreadyThere() + (discarded ? 0 : 1), b.discarded() + (discarded ? 1 : 0),
                b.projectListClosedBy(), b.projectListClosedAt(), b.classification()));
    }

    @Override
    public synchronized Optional<IntakeBatch> find(CompanyId companyId, IntakeBatchId id) {
        return Optional.ofNullable(batches.get(id)).filter(b -> b.companyId().equals(companyId));
    }

    @Override
    public synchronized Optional<IntakeBatch> findActive(CompanyId companyId) {
        return batches.values().stream().filter(b -> b.companyId().equals(companyId)
                && (b.state() == IntakeState.OPEN || b.state() == IntakeState.READING)).findFirst();
    }

    @Override
    public synchronized List<IntakeBatch> findOpen(CompanyId companyId) {
        return batches.values().stream().filter(b -> b.companyId().equals(companyId) && b.state() != IntakeState.CLOSED)
                .sorted(java.util.Comparator.comparing(IntakeBatch::createdAt).reversed()).toList();
    }

    @Override
    public synchronized List<IntakeBatch> findClosed(CompanyId companyId) {
        return batches.values().stream().filter(b -> b.companyId().equals(companyId) && b.state() == IntakeState.CLOSED)
                .sorted(java.util.Comparator.comparing(IntakeBatch::createdAt).reversed()).toList();
    }

    @Override
    public synchronized List<IntakeBatch> findReadingOrInReview() {
        return batches.values().stream()
                .filter(b -> b.state() == IntakeState.READING || b.state() == IntakeState.IN_REVIEW).toList();
    }

    @Override
    public synchronized void save(ProjectCandidate candidate) {
        candidates.put(candidate.batchId().value() + "/" + candidate.name(), candidate);
    }

    @Override
    public synchronized List<ProjectCandidate> candidates(CompanyId companyId, IntakeBatchId batchId) {
        return candidates.values().stream()
                .filter(c -> c.companyId().equals(companyId) && c.batchId().equals(batchId)).toList();
    }

    @Override
    public synchronized void save(IntakeProposal proposal) {
        proposals.put(proposal.id(), proposal);
    }

    @Override
    public synchronized void addProposals(List<IntakeProposal> added) {
        added.forEach(p -> {
            boolean same = proposals.values().stream().anyMatch(q -> q.batchId().equals(p.batchId())
                    && q.documentId().equals(p.documentId()) && q.kind() == p.kind()
                    && q.targetDocumentId().equals(p.targetDocumentId()) && q.targetProjectId().equals(p.targetProjectId()));
            if (!same) {
                proposals.put(p.id(), p);
            }
        });
    }

    @Override
    public synchronized List<IntakeProposal> proposals(CompanyId companyId, IntakeBatchId batchId) {
        return proposals.values().stream()
                .filter(p -> p.companyId().equals(companyId) && p.batchId().equals(batchId)).toList();
    }

    private final java.util.Map<DocumentId, String> types = new java.util.HashMap<>();

    @Override
    public synchronized void saveClassification(CompanyId companyId, IntakeBatchId batchId,
            java.util.Map<DocumentId, String> newTypes, List<List<IntakeProposal>> groups,
            List<ClassifiedDocument> rows) {
        groups.forEach(this::addProposals);
        types.putAll(newTypes);
        rows.forEach(r -> {
            classified.putIfAbsent(r.id(), r);
            classifiedIn.putIfAbsent(r.id(), batchId);
        });
    }

    @Override
    public synchronized List<ClassifiedDocument> classifiedGroup(CompanyId companyId, IntakeBatchId batchId,
            String group) {
        if (documents == null) {
            throw new IllegalStateException("Crea el repositorio con los documentos para leer las filas");
        }
        return classified.values().stream().filter(r -> batchId.equals(classifiedIn.get(r.id())))
                .map(r -> java.util.Map.entry(r, documents.get(r.id()).orElseThrow()))
                .filter(e -> e.getValue().companyId().equals(companyId) && !e.getValue().withdrawn())
                .filter(e -> effectiveGroup(e.getKey(), e.getValue()).equals(Optional.of(group)))
                .sorted(java.util.Comparator.comparing(e -> documents.seqOf(e.getKey().id())))
                .map(e -> new ClassifiedDocument(e.getKey().id(), Optional.of(group), e.getKey().caseNumber(),
                        e.getKey().scan(), e.getKey().signature(), e.getValue().intakePending()))
                .toList();
    }

    private static Optional<String> effectiveGroup(ClassifiedDocument row, Document d) {
        return !d.intakePending() && d.projectId().isPresent()
                ? d.projectId().map(p -> p.value().toString()) : row.group();
    }

    /** Las filas guardadas, tal cual: para comprobar lo que deja la clasificación. */
    public synchronized List<ClassifiedDocument> classifiedRows() {
        return List.copyOf(classified.values());
    }

    @Override
    public synchronized java.util.Map<DocumentId, String> intakeTypes(CompanyId companyId, IntakeBatchId batchId) {
        return java.util.Map.copyOf(types);
    }
}
