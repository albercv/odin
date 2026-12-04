package com.e2d.odin.application.intake;

import com.e2d.odin.application.port.DocumentRepository;
import com.e2d.odin.application.port.IdGenerator;
import com.e2d.odin.application.port.IntakeDocument;
import com.e2d.odin.application.port.IntakeRepository;
import com.e2d.odin.application.port.ProjectProposer;
import com.e2d.odin.application.intake.ClassificationProgress.Stage;
import com.e2d.odin.application.shared.InstallationSettings;
import com.e2d.odin.domain.intake.CaseFileRules;
import com.e2d.odin.domain.intake.ClassificationFailureKind;
import com.e2d.odin.domain.intake.DecisionState;
import com.e2d.odin.domain.intake.DuplicateFinder;
import com.e2d.odin.domain.intake.TextSimilarity.IdPair;
import com.e2d.odin.domain.intake.IntakeBatch;
import com.e2d.odin.domain.intake.IntakeCounts;
import com.e2d.odin.domain.intake.IntakeProposal;
import com.e2d.odin.domain.intake.IntakeState;
import com.e2d.odin.domain.intake.ProjectMatch;
import com.e2d.odin.domain.intake.ProjectRules;
import com.e2d.odin.domain.intake.ProposalConfidence;
import com.e2d.odin.domain.intake.ProposalKind;
import com.e2d.odin.domain.intake.ProposalSource;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.DocumentId;
import com.e2d.odin.domain.shared.ProjectId;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Trabajo periódico de la primera carga: cuando un lote en lectura ya no tiene nada por leer, escribe las propuestas de
 * proyecto, ficha de caso, enlaces y duplicados de sus documentos y lo pasa a IN_REVIEW. Solo escribe propuestas (D2):
 * ningún documento cambia hasta que una persona las confirme. Cada propuesta lleva su cita literal (D-008).
 * <p>
 * Primero las reglas; el modelo local solo para lo que no dé HIGH, y solo con la cola del lector de la empresa vacía,
 * para que el OCR y el modelo no estén cargados a la vez. Si hay modelo y la cola está ocupada, el lote espera.
 * Un lote no se clasifica hasta que el administrador da la lista de proyectos por terminada (D6, spec 4.4); con
 * ninguno confirmado no hay propuestas de proyecto y sí el resto. Varios candidatos sin desempate dan una propuesta LOW
 * por candidato. No hay propuesta COMPANY_WIDE: las reglas del
 * estudio no tienen ninguna señal explícita de «de toda la empresa», así que lo decide la persona en la bandeja.
 * <p>
 * Sin tener todos los textos a la vez (encargo 37): una pasada por tandas para las propuestas de cada documento, que
 * deja de cada uno solo su proyecto, si es ficha de caso y su firma de duplicados; otra por tandas para los enlaces a
 * las fichas; y los duplicados proyecto a proyecto, preparando solo los documentos de sus parejas. Se guarda por tandas:
 * si se corta, la siguiente pasada sigue donde quedó (lo ya propuesto no se repite).
 */
public class ClassifyIntake {

    /** Documentos por tanda: unos 3 MB de texto con el archivo ficticio (34.000 caracteres de media). */
    static final int PAGE_SIZE = 100;
    private static final int REASON_MAX = IntakeProposal.MAX_REASON;

    private final IntakeRepository intake;
    private final DocumentRepository documents;
    private final Optional<ProjectProposer> proposer;
    private final IdGenerator ids;
    private final InstallationSettings installation;
    private final Clock clock;
    private final int pageSize;
    private final ClassificationProgress progress;

    public ClassifyIntake(IntakeRepository intake, DocumentRepository documents, Optional<ProjectProposer> proposer,
            IdGenerator ids, InstallationSettings installation, Clock clock, ClassificationProgress progress) {
        this(intake, documents, proposer, ids, installation, clock, PAGE_SIZE, progress);
    }

    public ClassifyIntake(IntakeRepository intake, DocumentRepository documents, Optional<ProjectProposer> proposer,
            IdGenerator ids, InstallationSettings installation, Clock clock, int pageSize,
            ClassificationProgress progress) {
        this.intake = intake;
        this.documents = documents;
        this.proposer = proposer;
        this.ids = ids;
        this.installation = installation;
        this.clock = clock;
        this.pageSize = pageSize;
        this.progress = progress;
    }

    /**
     * Clasifica los lotes en lectura y cierra los que ya no tienen nada por decidir (si no, no tendrían salida). Un lote
     * con fallo espera a que lo reintenten; uno con la marca de inicio de una pasada anterior se cortó a mitad.
     */
    public void execute() {
        for (IntakeBatch batch : intake.findReadingOrInReview()) {
            if (batch.state() != IntakeState.READING) {
                IntakeBatches.closeIfDone(intake, documents, batch, clock.instant());
            } else if (batch.classification().startedAt().isPresent()) { // un lote con fallo nunca tiene marca de inicio
                intake.save(batch.failClassification(ClassificationFailureKind.INTERRUPTED, clock.instant()));
            } else if (!batch.classificationFailed()) {
                classifyOrFail(batch);
            }
        }
    }

    /** Ningún fallo en silencio: el lote queda marcado y el fallo sube con el lote, aunque no se pueda guardar la marca. */
    private void classifyOrFail(IntakeBatch batch) {
        try {
            classify(batch);
        } catch (Throwable e) { // también OutOfMemoryError: es el fallo que hay que ver
            progress.finish(batch.id());
            IntakeClassificationFailed failed = new IntakeClassificationFailed(batch.id(), batch.companyId(), e);
            ClassificationFailureKind kind = e instanceof OutOfMemoryError ? ClassificationFailureKind.OUT_OF_MEMORY
                    : ClassificationFailureKind.ERROR;
            try {
                markFailed(batch, kind);
            } catch (Throwable saving) {
                failed.addSuppressed(saving);
            }
            throw failed;
        }
    }

    /** Solo si sigue en lectura: un fallo después de pasarlo a revisión llega con la clasificación ya terminada. */
    private void markFailed(IntakeBatch batch, ClassificationFailureKind kind) {
        intake.find(batch.companyId(), batch.id()).filter(b -> b.state() == IntakeState.READING)
                .ifPresent(b -> intake.save(b.failClassification(kind, clock.instant())));
    }

    /** Lo que se sabe de un lote durante una pasada: lo poco de cada documento, nunca su texto. */
    private static final class Run {
        final IntakeBatch batch;
        final Map<String, ProjectId> confirmed = new LinkedHashMap<>();
        final Map<DocumentId, String> projectOf = new HashMap<>();
        final Set<DocumentId> withProjectProposal = new HashSet<>();
        final Set<DocumentId> done;
        final Set<String> known;
        final Map<DocumentId, String> caseNumbers = new LinkedHashMap<>();
        final Map<String, List<DuplicateFinder.Signature>> signatures = new LinkedHashMap<>();
        final List<IntakeProposal> made = new ArrayList<>();
        boolean modelAllowed;

        Run(IntakeBatch batch, List<IntakeProposal> existing) {
            this.batch = batch;
            this.done = existing.stream().map(IntakeProposal::documentId).collect(Collectors.toSet());
            this.known = existing.stream().map(ClassifyIntake::key).collect(Collectors.toSet());
        }

        CompanyId company() {
            return batch.companyId();
        }
    }

    private void classify(IntakeBatch batch) {
        IntakeCounts counts = IntakeBatches.counts(documents, installation, batch.companyId(), batch.id());
        if (counts.pending() == 0) {
            finish(batch); // vacío o todo retirado: no hay nada que clasificar ni que decidir
            return;
        }
        if (!batch.projectListClosed() || counts.reading() > 0) {
            return;
        }
        // sin lector OCR no hay cola del lector que esperar: lo que espera al lector no se está leyendo
        boolean readerBusy = installation.scannedDocumentsSupported() && documents.readerQueueBusy(batch.companyId());
        if (proposer.isPresent() && readerBusy) {
            return;
        }
        intake.save(batch.startClassification(clock.instant()));
        Run run = start(batch);
        proposeAll(run, counts.read());
        linkCases(run, counts.read());
        findDuplicates(run);
        finish(batch);
    }

    private Run start(IntakeBatch batch) {
        List<IntakeProposal> existing = intake.proposals(batch.companyId(), batch.id());
        Run run = new Run(batch, existing);
        run.modelAllowed = proposer.isPresent();
        intake.candidates(run.company(), batch.id()).stream().filter(c -> c.state() == DecisionState.CONFIRMED)
                .forEach(c -> run.confirmed.put(c.name(), c.projectId().orElseThrow()));
        List<IntakeProposal> projects = existing.stream().filter(p -> p.kind() == ProposalKind.PROJECT).toList();
        rememberUnambiguous(run, projects);
        projects.forEach(p -> run.withProjectProposal.add(p.documentId()));
        return run;
    }

    private void finish(IntakeBatch batch) {
        progress.finish(batch.id());
        IntakeBatch inReview = batch.finishReading();
        intake.save(inReview);
        IntakeBatches.closeIfDone(intake, documents, inReview, clock.instant());
    }

    /** Recorre los documentos del lote por tandas, en orden de llegada, y cuenta los hechos de la etapa. */
    private void forEachPage(Run run, Stage stage, int total, Consumer<List<IntakeDocument>> action) {
        long after = 0;
        int done = 0;
        progress.advance(run.batch.id(), stage, done, total, clock.instant());
        List<IntakeDocument> page = documents.intakeReadyDocuments(run.company(), run.batch.id(), after, pageSize);
        while (!page.isEmpty()) {
            action.accept(page);
            done += page.size();
            progress.advance(run.batch.id(), stage, done, total, clock.instant());
            after = page.get(page.size() - 1).seq();
            page = documents.intakeReadyDocuments(run.company(), run.batch.id(), after, pageSize);
        }
    }

    /** Primera pasada: las propuestas de cada documento y su tipo, guardadas por tandas. */
    private void proposeAll(Run run, int total) {
        forEachPage(run, Stage.PROPOSALS, total, page -> {
            Map<DocumentId, String> types = new HashMap<>();
            for (IntakeDocument d : page) {
                if (!run.done.contains(d.id())) {
                    proposeFor(run, d);
                }
                remember(run, d);
                CaseFileRules.documentType(d.text()).ifPresent(t -> types.put(d.id(), t));
            }
            save(run, types);
        });
    }

    /**
     * Lo que se queda de un documento para las pasadas siguientes: el número si es una ficha de caso y, si entra en los
     * duplicados, su firma en el grupo de su proyecto. Un documento con un único proyecto propuesto se compara en ese
     * proyecto; sin ninguna propuesta de proyecto, en el grupo "" (como en el estudio); los ambiguos, con nadie.
     */
    private void remember(Run run, IntakeDocument d) {
        CaseFileRules.CaseMark mark = CaseFileRules.detect(d.text());
        if (mark.caseFile() && mark.number().isPresent()) {
            run.caseNumbers.put(d.id(), mark.number().get());
        }
        String project = run.projectOf.get(d.id());
        if (project == null && run.withProjectProposal.contains(d.id())) {
            return;
        }
        run.signatures.computeIfAbsent(project == null ? "" : project, k -> new ArrayList<>())
                .add(DuplicateFinder.sign(d.id().value().toString(), d.scan(), d.text()));
    }

    /** Guarda lo propuesto en la tanda que no estuviera ya guardado, documento a documento, y los tipos. */
    private void save(Run run, Map<DocumentId, String> types) {
        List<List<IntakeProposal>> groups = run.made.stream().filter(p -> run.known.add(key(p)))
                .collect(Collectors.groupingBy(IntakeProposal::documentId, LinkedHashMap::new, Collectors.toList()))
                .values().stream().toList();
        run.made.clear();
        if (!groups.isEmpty() || !types.isEmpty()) {
            intake.saveClassification(run.company(), run.batch.id(), types, groups, List.of());
        }
    }

    /** El proyecto propuesto de un documento solo cuenta para enlaces y duplicados si es uno solo. */
    private void rememberUnambiguous(Run run, List<IntakeProposal> projects) {
        projects.stream().collect(Collectors.groupingBy(IntakeProposal::documentId)).values().stream()
                .filter(group -> group.size() == 1).map(group -> group.get(0))
                .forEach(p -> p.targetProjectId().ifPresent(id -> run.projectOf.put(p.documentId(), id.value().toString())));
    }

    private static String key(IntakeProposal p) {
        return p.documentId().value() + "/" + p.kind() + "/" + p.targetDocumentId().map(d -> d.value().toString()).orElse("")
                + "/" + p.targetProjectId().map(x -> x.value().toString()).orElse("");
    }

    private void proposeFor(Run run, IntakeDocument d) {
        List<IntakeProposal> projects = projectProposals(run, d);
        run.made.addAll(projects);
        rememberUnambiguous(run, projects);
        projects.forEach(p -> run.withProjectProposal.add(p.documentId()));
        CaseFileRules.CaseMark mark = CaseFileRules.detect(d.text());
        if (mark.caseFile() && !mark.reason().isBlank()) {
            run.made.add(proposal(run, d.id(), ProposalKind.CASE_MARK, Optional.empty(), Optional.empty(),
                    mark.number(), ProposalConfidence.HIGH, ProposalSource.RULES, mark.reason()));
        }
    }
    /**
     * Un HIGH de las reglas; si no, varios candidatos sin desempate (uno LOW por candidato, con su cita); si las reglas
     * no encuentran ningún proyecto, el modelo (LOW); y, con un ganador LOW, ese.
     */
    private List<IntakeProposal> projectProposals(Run run, IntakeDocument d) {
        List<String> names = List.copyOf(run.confirmed.keySet());
        if (names.isEmpty()) {
            return List.of();
        }
        ProjectMatch match = ProjectRules.match(d.text(), names, folderOf(d));
        boolean usable = match.project().isPresent() && !match.reason().isBlank();
        if (usable && match.confidence() == ProposalConfidence.HIGH) {
            return List.of(project(run, d, match.project().get(), ProposalConfidence.HIGH, match.source(),
                    match.reason()));
        }
        if (match.project().isEmpty() && match.candidates().size() > 1) {
            return match.candidates().stream().map(c -> candidateProposal(run, d, c)).flatMap(Optional::stream)
                    .toList();
        }
        Optional<String> byModel = run.modelAllowed && match.candidates().isEmpty() ? ask(names, d.text())
                : Optional.empty();
        if (byModel.isPresent() && !beginning(d.text()).isBlank()) {
            return List.of(project(run, d, byModel.get(), ProposalConfidence.LOW, ProposalSource.MODEL,
                    beginning(d.text())));
        }
        return usable ? List.of(project(run, d, match.project().get(), ProposalConfidence.LOW, match.source(),
                match.reason())) : List.of();
    }

    /** La cita propia de un candidato: la de las reglas con ese nombre como única lista. */
    private Optional<IntakeProposal> candidateProposal(Run run, IntakeDocument d, String name) {
        String reason = ProjectRules.match(d.text(), List.of(name), Optional.empty()).reason();
        return reason.isBlank() ? Optional.empty()
                : Optional.of(project(run, d, name, ProposalConfidence.LOW, ProposalSource.RULES, reason));
    }

    /** El modelo no debería lanzar, pero un fallo suyo no tumba el lote: no propone nada. */
    private Optional<String> ask(List<String> names, String text) {
        try {
            return proposer.orElseThrow().propose(names, text).filter(names::contains);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private IntakeProposal project(Run run, IntakeDocument d, String name, ProposalConfidence confidence,
            ProposalSource source, String reason) {
        return proposal(run, d.id(), ProposalKind.PROJECT, Optional.of(run.confirmed.get(name)), Optional.empty(),
                Optional.empty(), confidence, source, reason);
    }

    /** El principio literal del texto que se le dio al modelo: nunca su respuesta. */
    private static String beginning(String text) {
        return cut(text.strip());
    }

    private static Optional<String> folderOf(IntakeDocument d) {
        return d.path().filter(p -> p.contains("/")).map(p -> p.substring(0, p.lastIndexOf('/')));
    }

    /** Una ficha de caso con su número y la forma en que se cita. */
    private record CaseCard(DocumentId id, String number, Pattern citation) {
    }

    /** Segunda pasada: un documento que cita el número de una ficha de caso del mismo proyecto propuesto. */
    private void linkCases(Run run, int total) {
        Map<String, List<CaseCard>> cards = new HashMap<>();
        run.caseNumbers.forEach((id, number) -> {
            String project = run.projectOf.get(id);
            if (project != null) {
                cards.computeIfAbsent(project, k -> new ArrayList<>()).add(new CaseCard(id, number, citation(number)));
            }
        });
        if (cards.isEmpty()) {
            return;
        }
        forEachPage(run, Stage.CASE_LINKS, total, page -> {
            page.forEach(d -> cards.getOrDefault(run.projectOf.get(d.id()), List.of()).forEach(card -> link(run, d, card)));
            save(run, Map.of());
        });
    }

    private void link(Run run, IntakeDocument d, CaseCard card) {
        Matcher m = card.citation().matcher(d.text());
        if (!d.id().equals(card.id()) && m.find()) {
            run.made.add(proposal(run, d.id(), ProposalKind.CASE_LINK, Optional.empty(), Optional.of(card.id()),
                    Optional.of(card.number()), ProposalConfidence.HIGH, ProposalSource.RULES, cut(m.group())));
        }
    }

    /** «Caso 2024-342» y «Número de caso: 2024-342», con guion o raya. */
    private static Pattern citation(String number) {
        String[] parts = number.split("-");
        return Pattern.compile("(?i)\\bcaso\\s*:?\\s*" + parts[0] + "\\s*[-–]\\s*" + parts[1] + "\\b");
    }

    /**
     * Tercera pasada: los duplicados de cada grupo, preparando solo los documentos de sus parejas y soltándolos al
     * acabar el grupo.
     * shortcut: la memoria crece con el grupo mayor (unos 46 KB por documento con parejas del archivo ficticio); el peor
     * caso es un lote sin ningún proyecto confirmado. Si un grupo no cupiera, juzgar por tandas de parejas.
     */
    private void findDuplicates(Run run) {
        int done = 0;
        int total = run.signatures.size();
        progress.advance(run.batch.id(), Stage.DUPLICATES, done, total, clock.instant());
        for (List<DuplicateFinder.Signature> group : run.signatures.values()) {
            List<IdPair> pairs = DuplicateFinder.pairs(group);
            Map<String, DuplicateFinder.Prepared> prepared = prepare(run, pairs);
            pairs.stream().filter(p -> prepared.containsKey(p.first()) && prepared.containsKey(p.second()))
                    .flatMap(p -> DuplicateFinder.judge(prepared.get(p.first()), prepared.get(p.second())).stream())
                    .filter(dup -> !dup.reason().isBlank()).forEach(dup -> run.made.add(duplicate(run, dup)));
            save(run, Map.of());
            progress.advance(run.batch.id(), Stage.DUPLICATES, ++done, total, clock.instant());
        }
    }

    private Map<String, DuplicateFinder.Prepared> prepare(Run run, List<IdPair> pairs) {
        List<DocumentId> wanted = pairs.stream().flatMap(p -> Stream.of(p.first(), p.second())).distinct()
                .map(id -> new DocumentId(UUID.fromString(id))).toList();
        Map<String, DuplicateFinder.Prepared> out = new HashMap<>();
        for (int i = 0; i < wanted.size(); i += pageSize) {
            List<DocumentId> slice = wanted.subList(i, Math.min(wanted.size(), i + pageSize));
            for (IntakeDocument d : documents.intakeReadyDocuments(run.company(), run.batch.id(), slice)) {
                String id = d.id().value().toString();
                out.put(id, DuplicateFinder.prepare(new DuplicateFinder.Candidate(id, "", d.scan(), d.text())));
            }
        }
        return out;
    }

    private IntakeProposal duplicate(Run run, DuplicateFinder.Duplicate dup) {
        return proposal(run, new DocumentId(UUID.fromString(dup.documentId())), dup.kind(), Optional.empty(),
                Optional.of(new DocumentId(UUID.fromString(dup.otherId()))), Optional.empty(), ProposalConfidence.HIGH,
                ProposalSource.RULES, cut(dup.reason()));
    }

    private IntakeProposal proposal(Run run, DocumentId document, ProposalKind kind, Optional<ProjectId> project,
            Optional<DocumentId> target, Optional<String> caseNumber, ProposalConfidence confidence,
            ProposalSource source, String reason) {
        return new IntakeProposal(ids.newId(), run.company(), run.batch.id(), document, kind, project, target,
                caseNumber, confidence, source, reason, DecisionState.PROPOSED, Optional.empty(), Optional.empty());
    }

    private static String cut(String reason) {
        return reason.length() > REASON_MAX ? reason.substring(0, REASON_MAX) : reason;
    }
}
