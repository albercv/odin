package com.e2d.odin.application.intake;

import com.e2d.odin.application.fake.InMemoryAuditLog;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.e2d.odin.application.fake.Actors;
import com.e2d.odin.application.fake.Fixtures;
import com.e2d.odin.application.fake.InMemoryDocumentRepository;
import com.e2d.odin.application.fake.InMemoryIntakeRepository;
import com.e2d.odin.application.fake.InMemoryOrganizationRepository;
import com.e2d.odin.application.fake.MutableClock;
import com.e2d.odin.application.fake.SequenceIdGenerator;
import com.e2d.odin.application.port.IntakeDocument;
import com.e2d.odin.application.port.ProjectProposer;
import com.e2d.odin.application.shared.InstallationSettings;
import com.e2d.odin.domain.document.Document;
import com.e2d.odin.domain.document.DocumentPage;
import com.e2d.odin.domain.document.DocumentStatus;
import com.e2d.odin.domain.intake.CandidateOrigin;
import com.e2d.odin.domain.intake.ClassificationFailure;
import com.e2d.odin.domain.intake.ClassificationFailureKind;
import com.e2d.odin.domain.intake.ClassificationStatus;
import com.e2d.odin.domain.intake.DecisionState;
import com.e2d.odin.domain.intake.DuplicateFinder;
import com.e2d.odin.domain.intake.IntakeBatch;
import com.e2d.odin.domain.intake.IntakeBatchId;
import com.e2d.odin.domain.intake.IntakeChannel;
import com.e2d.odin.domain.intake.IntakeProposal;
import com.e2d.odin.domain.intake.IntakeState;
import com.e2d.odin.domain.intake.ProjectCandidate;
import com.e2d.odin.domain.intake.ProposalConfidence;
import com.e2d.odin.domain.intake.ProposalKind;
import com.e2d.odin.domain.intake.ProposalSource;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.ProjectId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClassifyIntakeTest {

    private static final String OLMO = "Calle Olmo 24";
    private static final String HAYA = "Calle Haya 2";
    private static final String AMBIGUOUS = "Informe general\nUna linea\nOtra linea\nObras en " + OLMO
            + " del bloque\nY tambien en " + HAYA + " del patio";
    private static final String OLMO_TEXT = "Comunidad: Comunidad de Propietarios Calle Olmo 24\nActa de la junta de marzo";

    private final InMemoryOrganizationRepository orgs = new InMemoryOrganizationRepository();
    private RuntimeException readFails;
    private final InMemoryDocumentRepository docs = new InMemoryDocumentRepository() {
        @Override
        public List<IntakeDocument> intakeReadyDocuments(CompanyId c, IntakeBatchId b, long afterSeq, int limit) {
            if (readFails != null) {
                throw readFails;
            }
            return super.intakeReadyDocuments(c, b, afterSeq, limit);
        }
    };
    private final InMemoryIntakeRepository intake = new InMemoryIntakeRepository(docs);
    private final SequenceIdGenerator ids = new SequenceIdGenerator();
    private final List<String> asked = new ArrayList<>();
    private Optional<String> modelAnswer = Optional.empty();
    private boolean modelFails;
    private Error modelError;
    private final ProjectProposer model = (projects, text) -> {
        asked.add(text);
        if (modelError != null) {
            throw modelError;
        }
        if (modelFails) {
            throw new IllegalStateException("el modelo se cae");
        }
        return modelAnswer;
    };
    private final CompanyId company = Fixtures.company(orgs);
    private final CompanyId other = Fixtures.company(orgs);
    private IntakeBatch batch;
    private ProjectId olmoId;
    private ProjectId hayaId;

    @BeforeEach
    void openReadingBatch() {
        batch = new StartIntake(intake, orgs, ids, new MutableClock(), new InMemoryAuditLog())
                .execute(Actors.companyAdmin(company), company, IntakeChannel.PANEL).startReading();
        intake.save(batch);
        olmoId = Fixtures.project(orgs, company);
        hayaId = Fixtures.project(orgs, company);
    }

    private boolean reader = true;

    private final MutableClock clock = new MutableClock();
    private final ClassificationProgress progress = new ClassificationProgress();

    private ClassifyIntake classify(boolean withModel) {
        return new ClassifyIntake(intake, docs, withModel ? Optional.of(model) : Optional.empty(), ids,
                new InstallationSettings("t", reader), clock, progress);
    }

    private Optional<ClassificationFailure> failure() {
        return intake.find(company, batch.id()).orElseThrow().classification().failure();
    }

    /** Un candidato confirmado y la lista terminada: lo que hace falta para clasificar. */
    private void confirmed(String name, ProjectId project) {
        candidate(name, DecisionState.CONFIRMED, Optional.of(project));
        listClosed();
    }

    private void candidate(String name, DecisionState state, Optional<ProjectId> project) {
        intake.save(new ProjectCandidate(company, batch.id(), name, CandidateOrigin.IMPORTED, 0, state, project));
    }

    private void listClosed() {
        IntakeBatch current = intake.find(company, batch.id()).orElseThrow();
        if (!current.projectListClosed()) {
            batch = current.closeProjectList(Actors.companyAdmin(company).userId(), java.time.Instant.EPOCH);
            intake.save(batch);
        }
    }

    private Document pending(String path, String text) {
        return pending(batch, path, text, "stub", DocumentStatus.READY);
    }

    private Document pending(IntakeBatch in, String path, String text, String reader, DocumentStatus status) {
        Document d = Fixtures.document(docs, in.companyId(), status).withIntake(in.id(), path);
        docs.save(d);
        docs.replacePages(d.id(), List.of(new DocumentPage(d.id(), 1, text, reader, "1")));
        return d;
    }

    private List<IntakeProposal> proposals(ProposalKind kind) {
        return intake.proposals(company, batch.id()).stream().filter(p -> p.kind() == kind).toList();
    }

    /** Falla al guardar las propuestas de un documento: el repositorio no guarda ninguna de esa tanda. */
    private final class FailingOnce extends InMemoryIntakeRepository {
        boolean armed;
        int writes;

        @Override
        public synchronized void save(IntakeProposal proposal) {
            if (armed && ++writes == 2) {
                armed = false;
                throw new IllegalStateException("se cae a mitad");
            }
            super.save(proposal);
        }

        @Override
        public synchronized void addProposals(List<IntakeProposal> added) {
            if (armed && added.size() >= 2) {
                armed = false;
                throw new IllegalStateException("se cae a mitad");
            }
            super.addProposals(added);
        }
    }

    private IntakeState state() {
        return intake.find(company, batch.id()).orElseThrow().state();
    }

    @Test
    void onlyReadyPendingDocumentsWithoutProposalsAreClassified() {
        confirmed(OLMO, olmoId);
        Document ready = pending("a/uno.pdf", OLMO_TEXT);
        pending(batch, "a/dos.pdf", OLMO_TEXT, "stub", DocumentStatus.FAILED);
        Document done = pending("a/tres.pdf", OLMO_TEXT);
        intake.save(new IntakeProposal(ids.newId(), company, batch.id(), done.id(), ProposalKind.PROJECT,
                Optional.of(olmoId), Optional.empty(), Optional.empty(), ProposalConfidence.HIGH, ProposalSource.RULES,
                "ya", DecisionState.PROPOSED, Optional.empty(), Optional.empty()));
        Document sinceDecided = Fixtures.readyDocument(docs, company, OLMO_TEXT);

        classify(false).execute();
        classify(false).execute();

        assertThat(proposals(ProposalKind.PROJECT)).extracting(IntakeProposal::documentId)
                .containsExactlyInAnyOrder(ready.id(), done.id()).doesNotContain(sinceDecided.id());
    }

    /** Encargo 39: la fila de cada documento, sin texto, es la marca de «ya clasificado»; la firma va también en los ambiguos. */
    @Test
    void theFirstPassLeavesARowForEveryDocumentAmbiguousOnesIncluded() {
        confirmed(OLMO, olmoId);
        confirmed(HAYA, hayaId);
        Document olmo = pending("a/uno.pdf", OLMO_TEXT);
        Document none = pending("a/dos.pdf", "Hola, esto es una carta");
        Document ambiguous = pending("a/tres.pdf", AMBIGUOUS);
        Document card = pending("a/caso.pdf", "FICHA DE CASO\nCaso 2024-342\nGoteras en " + OLMO);
        Document scan = pending(batch, "a/escaneo.pdf", OLMO_TEXT, "unlimited-ocr-2", DocumentStatus.READY);

        classify(false).execute();

        String olmoGroup = olmoId.value().toString();
        assertThat(intake.classifiedRows()).extracting(r -> r.id(), r -> r.group(), r -> r.caseNumber(), r -> r.scan())
                .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple(olmo.id(), Optional.of(olmoGroup),
                                Optional.empty(), false),
                        org.assertj.core.groups.Tuple.tuple(none.id(), Optional.of(""), Optional.empty(), false),
                        org.assertj.core.groups.Tuple.tuple(ambiguous.id(), Optional.empty(), Optional.empty(), false),
                        org.assertj.core.groups.Tuple.tuple(card.id(), Optional.of(olmoGroup), Optional.of("2024-342"),
                                false),
                        org.assertj.core.groups.Tuple.tuple(scan.id(), Optional.of(olmoGroup), Optional.empty(), true));
        assertThat(intake.classifiedRows()).allSatisfy(r -> assertThat(r.signature()).isPresent());
    }

    @Test
    void classifyingSavesTheDocumentTypeAndLeavesUnrecognisedOnesWithout() {
        confirmed(OLMO, olmoId);
        Document acta = pending("a/uno.pdf", "Acta de la junta de marzo\nComunidad de Propietarios Calle Olmo 24");
        Document other = pending("a/dos.pdf", "Hola, esto es una carta");

        classify(false).execute();

        assertThat(intake.intakeTypes(company, batch.id())).containsOnlyKeys(acta.id()).containsEntry(acta.id(), "acta")
                .doesNotContainKey(other.id());
    }

    @Test
    void rulesGiveAHighProjectWithTheLiteralReasonAndTheModelIsNotAsked() {
        confirmed(OLMO, olmoId);
        confirmed(HAYA, hayaId);
        Document d = pending("a/uno.pdf", OLMO_TEXT);

        classify(true).execute();

        IntakeProposal p = proposals(ProposalKind.PROJECT).get(0);
        assertThat(p.documentId()).isEqualTo(d.id());
        assertThat(p.targetProjectId()).contains(olmoId);
        assertThat(p.confidence()).isEqualTo(ProposalConfidence.HIGH);
        assertThat(p.source()).isEqualTo(ProposalSource.RULES);
        assertThat(OLMO_TEXT).contains(p.reason());
        assertThat(p.reason()).isNotBlank();
        assertThat(p.state()).isEqualTo(DecisionState.PROPOSED);
        assertThat(asked).isEmpty();
    }

    @Test
    void theFolderHintsTheProjectAndItsReasonIsTheFolder() {
        confirmed(OLMO, olmoId);
        pending("Calle Olmo 24/uno.pdf", "Un papel sin nombre de proyecto");

        classify(false).execute();

        IntakeProposal p = proposals(ProposalKind.PROJECT).get(0);
        assertThat(p.source()).isEqualTo(ProposalSource.FOLDER);
        assertThat(p.reason()).isEqualTo("Calle Olmo 24");
    }

    @Test
    void aProposalThatOnlyTheFolderSupportsIsLowAndTheModelIsNotAsked() {
        confirmed(OLMO, olmoId);
        confirmed(HAYA, hayaId);
        pending("Calle Olmo 24/uno.pdf", "Un papel sin nombre de proyecto");
        modelAnswer = Optional.of(HAYA);

        classify(true).execute();

        assertThat(proposals(ProposalKind.PROJECT)).singleElement().satisfies(p -> {
            assertThat(p.targetProjectId()).contains(olmoId);
            assertThat(p.confidence()).isEqualTo(ProposalConfidence.LOW);
            assertThat(p.source()).isEqualTo(ProposalSource.FOLDER);
        });
        assertThat(asked).isEmpty();
    }

    @Test
    void theModelIsAskedOnlyWhenRulesDoNotGiveHighAndAnswersWithLowAndTheLiteralStartOfTheText() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", "Carta sin proyecto en el texto");
        modelAnswer = Optional.of(OLMO);

        classify(true).execute();

        IntakeProposal p = proposals(ProposalKind.PROJECT).get(0);
        assertThat(p.targetProjectId()).contains(olmoId);
        assertThat(p.confidence()).isEqualTo(ProposalConfidence.LOW);
        assertThat(p.source()).isEqualTo(ProposalSource.MODEL);
        assertThat(p.reason()).isEqualTo("Carta sin proyecto en el texto");
        assertThat(asked).hasSize(1);
    }

    /** Con el modelo y la cola del lector ocupada por otros documentos, un lote sin escaneos propios espera, como antes. */
    @Test
    void withoutScansPendingItStillWaits() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", "Carta sin proyecto en el texto");
        Fixtures.document(docs, company, DocumentStatus.PENDING_READER);
        modelAnswer = Optional.of(OLMO);

        classify(true).execute();

        assertThat(asked).isEmpty();
        assertThat(proposals(ProposalKind.PROJECT)).isEmpty();
        assertThat(state()).isEqualTo(IntakeState.READING);
    }

    /** Encargo 39: con escaneos propios por leer, el lote no espera al lector; se clasifica solo con las reglas. */
    @Test
    void withScansPendingAndTheReaderQueueBusyTheBatchIsClassifiedWithRulesOnly() {
        confirmed(OLMO, olmoId);
        confirmed(HAYA, hayaId);
        pending("a/uno.pdf", "Carta sin proyecto en el texto");
        Document ambiguous = pending("a/dos.pdf", AMBIGUOUS);
        pending(batch, "a/escaneo.pdf", "", "stub", DocumentStatus.PENDING_READER);
        modelAnswer = Optional.of(OLMO);

        classify(true).execute();

        assertThat(asked).isEmpty();
        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(proposals(ProposalKind.PROJECT)).hasSize(2).allSatisfy(p -> {
            assertThat(p.documentId()).isEqualTo(ambiguous.id());
            assertThat(p.confidence()).isEqualTo(ProposalConfidence.LOW);
            assertThat(p.source()).isEqualTo(ProposalSource.RULES);
        });
    }

    @Test
    void theReaderQueueOfAnotherCompanyDoesNotHoldTheModel() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", "Carta sin proyecto en el texto");
        Fixtures.document(docs, other, DocumentStatus.READER_PROCESSING);
        modelAnswer = Optional.of(OLMO);

        classify(true).execute();

        assertThat(asked).hasSize(1);
        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
    }

    @Test
    void aFailingModelProposesNothingAndDoesNotStopTheBatch() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", "Carta sin proyecto en el texto");
        modelFails = true;

        classify(true).execute();

        assertThat(proposals(ProposalKind.PROJECT)).isEmpty();
        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
    }

    @Test
    void aModelAnswerOutsideTheConfirmedListIsDiscarded() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", "Carta sin proyecto en el texto");
        modelAnswer = Optional.of("Calle Inventada 1");

        classify(true).execute();

        assertThat(proposals(ProposalKind.PROJECT)).isEmpty();
    }

    @Test
    void nothingIsClassifiedUntilTheListIsClosedEvenWithCandidatesConfirmedOneByOne() {
        candidate(OLMO, DecisionState.PROPOSED, Optional.empty());
        candidate(HAYA, DecisionState.PROPOSED, Optional.empty());
        pending("a/uno.pdf", OLMO_TEXT);
        pending("a/dos.pdf", "Comunidad: Comunidad de Propietarios Calle Haya 2\nActa");
        pending("a/caso.pdf", "FICHA DE CASO\nCaso 2024-342\nGoteras en " + OLMO);

        classify(true).execute();
        candidate(OLMO, DecisionState.CONFIRMED, Optional.of(olmoId));
        classify(true).execute();

        assertThat(intake.proposals(company, batch.id())).isEmpty();
        assertThat(asked).isEmpty();
        assertThat(state()).isEqualTo(IntakeState.READING);

        candidate(HAYA, DecisionState.CONFIRMED, Optional.of(hayaId));
        listClosed();
        classify(true).execute();

        assertThat(proposals(ProposalKind.PROJECT)).extracting(p -> p.targetProjectId().orElseThrow())
                .containsExactlyInAnyOrder(olmoId, olmoId, hayaId);
        assertThat(proposals(ProposalKind.CASE_MARK)).hasSize(1);
        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
    }

    @Test
    void aClosedListWithEveryCandidateRejectedClassifiesWithoutProjectProposals() {
        candidate(OLMO, DecisionState.REJECTED, Optional.empty());
        listClosed();
        pending("a/uno.pdf", OLMO_TEXT);
        pending("a/caso.pdf", "FICHA DE CASO\nCaso 2024-342\nGoteras en " + OLMO);
        modelAnswer = Optional.of(OLMO);

        classify(true).execute();

        assertThat(proposals(ProposalKind.PROJECT)).isEmpty();
        assertThat(asked).isEmpty();
        assertThat(proposals(ProposalKind.CASE_MARK)).hasSize(1);
        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
    }

    @Test
    void anAmbiguousDocumentGetsOneLowProposalPerCandidateEachWithItsOwnReasonAndTheModelIsNotAsked() {
        confirmed(OLMO, olmoId);
        confirmed(HAYA, hayaId);
        String text = "Informe general\nUna linea\nOtra linea\nObras en " + OLMO + " del bloque\nY tambien en " + HAYA + " del patio";
        Document d = pending("a/uno.pdf", text);
        modelAnswer = Optional.of(OLMO);

        classify(true).execute();

        List<IntakeProposal> ps = proposals(ProposalKind.PROJECT);
        assertThat(ps).extracting(IntakeProposal::documentId).containsOnly(d.id());
        assertThat(ps).extracting(p -> p.targetProjectId().orElseThrow()).containsExactlyInAnyOrder(olmoId, hayaId);
        assertThat(ps).allSatisfy(p -> {
            assertThat(p.confidence()).isEqualTo(ProposalConfidence.LOW);
            assertThat(p.source()).isEqualTo(ProposalSource.RULES);
        });
        assertThat(ps).filteredOn(p -> p.targetProjectId().get().equals(olmoId)).singleElement()
                .satisfies(p -> assertThat(p.reason()).contains(OLMO).doesNotContain(HAYA));
        assertThat(ps).filteredOn(p -> p.targetProjectId().get().equals(hayaId)).singleElement()
                .satisfies(p -> assertThat(p.reason()).contains(HAYA).doesNotContain(OLMO));
        assertThat(asked).isEmpty();
    }

    @Test
    void aCaseFileGetsACaseMarkWithItsNumberAndLiteralReason() {
        confirmed(OLMO, olmoId);
        Document caso = pending("a/caso.pdf", "FICHA DE CASO\nCaso 2024-342\nGoteras en " + OLMO);

        classify(false).execute();

        IntakeProposal p = proposals(ProposalKind.CASE_MARK).get(0);
        assertThat(p.documentId()).isEqualTo(caso.id());
        assertThat(p.caseNumber()).contains("2024-342");
        assertThat(p.reason()).isEqualTo("FICHA DE CASO");
        assertThat(p.confidence()).isEqualTo(ProposalConfidence.HIGH);
    }

    @Test
    void aDocumentThatQuotesTheCaseNumberOfTheSameProjectGetsACaseLinkWithTheCitation() {
        confirmed(OLMO, olmoId);
        confirmed(HAYA, hayaId);
        Document caso = pending("a/caso.pdf", "FICHA DE CASO\nCaso 2024-342\nGoteras en " + OLMO);
        Document carta = pending("a/carta.pdf", OLMO_TEXT + "\nVer el Caso 2024-342 abierto.");
        pending("b/otra.pdf", "Comunidad: Comunidad de Propietarios " + HAYA + "\nVer el Caso 2024-342 abierto.");

        classify(false).execute();

        List<IntakeProposal> links = proposals(ProposalKind.CASE_LINK);
        assertThat(links).hasSize(1);
        assertThat(links.get(0).documentId()).isEqualTo(carta.id());
        assertThat(links.get(0).targetDocumentId()).contains(caso.id());
        assertThat(links.get(0).caseNumber()).contains("2024-342");
        assertThat(links.get(0).reason()).isEqualTo("Caso 2024-342");
    }

    @Test
    void aScanOfTheSameProjectIsProposedAsSameAsScanWithTheOriginalAsTarget() {
        confirmed(OLMO, olmoId);
        String body = OLMO_TEXT + "\nIncluye una derrama de 1.200 euros acordada el 12 de marzo de 2024 para el "
                + "arreglo del tejado del bloque segundo con la empresa constructora local";
        Document original = pending(batch, "a/acta.pdf", body, "pdfbox", DocumentStatus.READY);
        Document scan = pending(batch, "a/acta-escaneada.pdf", body, "unlimited-ocr-2", DocumentStatus.READY);

        classify(false).execute();

        IntakeProposal p = proposals(ProposalKind.SAME_AS_SCAN).get(0);
        assertThat(p.documentId()).isEqualTo(scan.id());
        assertThat(p.targetDocumentId()).contains(original.id());
        assertThat(p.reason()).isNotBlank();
        assertThat(body).contains(p.reason());
    }

    @Test
    void similarDocumentsOfDifferentProjectsAreNeverProposedAsDuplicates() {
        confirmed(OLMO, olmoId);
        confirmed(HAYA, hayaId);
        String tail = "\nIncluye una derrama de 1.200 euros acordada el 12 de marzo de 2024 para el "
                + "arreglo del tejado del bloque segundo con la empresa constructora local";
        pending(batch, "a/acta.pdf", OLMO_TEXT + tail, "pdfbox", DocumentStatus.READY);
        pending(batch, "b/acta.pdf", OLMO_TEXT.replace(OLMO, HAYA) + tail, "unlimited-ocr-2", DocumentStatus.READY);

        classify(false).execute();

        assertThat(proposals(ProposalKind.SAME_AS_SCAN)).isEmpty();
        assertThat(proposals(ProposalKind.SUPERSEDES)).isEmpty();
    }

    @Test
    void thereIsNoCompanyWideProposalWithoutAnExplicitSignal() {
        confirmed(OLMO, olmoId);
        pending("a/norma.pdf", "NORMA INTERNA\nAprobación de gastos de la empresa");

        classify(true).execute();

        assertThat(proposals(ProposalKind.COMPANY_WIDE)).isEmpty();
        assertThat(proposals(ProposalKind.PROJECT)).isEmpty();
    }

    @Test
    void everyProposalCarriesALiteralReasonOfAtMost300Characters() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", "Comunidad: Comunidad de Propietarios " + OLMO + " " + "x".repeat(400));
        pending("a/dos.pdf", "FICHA DE CASO\nCaso 2024-342");
        pending("a/tres.pdf", "z".repeat(500));
        modelAnswer = Optional.of(OLMO);

        classify(true).execute();

        assertThat(intake.proposals(company, batch.id())).isNotEmpty().allSatisfy(p -> {
            assertThat(p.reason()).isNotBlank();
            assertThat(p.reason().length()).isLessThanOrEqualTo(300);
        });
    }

    @Test
    void whenNothingIsLeftToReadOrProposeTheBatchGoesToInReviewOnceAndDocumentsAreUntouched() {
        confirmed(OLMO, olmoId);
        Document d = pending("a/uno.pdf", OLMO_TEXT);

        classify(false).execute();
        classify(false).execute();

        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(docs.all()).filteredOn(x -> x.id().equals(d.id())).singleElement().satisfies(x -> {
            assertThat(x.intakePending()).isTrue();
            assertThat(x.projectId()).isEmpty();
        });
        assertThat(proposals(ProposalKind.PROJECT)).hasSize(1);
    }

    @Test
    void theBatchStaysInReadingWhileAnyDocumentIsStillBeingRead() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", OLMO_TEXT);
        // encargo 39: con la lista terminada, un escaneo sin texto ya no detiene el lote; lo demás que se lee, sí
        pending(batch, "a/texto.pdf", "", "stub", DocumentStatus.PROCESSING);

        classify(false).execute();

        assertThat(state()).isEqualTo(IntakeState.READING);
        assertThat(intake.proposals(company, batch.id())).isEmpty();
    }

    @Test
    void withoutAReaderTheScansWaitingForItDoNotHoldTheBatchOrTheModelAndStayUnplaced() {
        reader = false;
        confirmed(OLMO, olmoId);
        Document ready = pending("a/uno.pdf", "Carta sin proyecto en el texto");
        Document scan = pending(batch, "a/escaneo.pdf", "", "stub", DocumentStatus.PENDING_READER);
        Fixtures.document(docs, company, DocumentStatus.PENDING_READER);
        modelAnswer = Optional.of(OLMO);

        classify(true).execute();

        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(asked).hasSize(1);
        assertThat(proposals(ProposalKind.PROJECT)).extracting(IntakeProposal::documentId).containsExactly(ready.id());
        assertThat(new ListUnplacedDocuments(intake, docs).execute(Actors.companyAdmin(company), company, batch.id()))
                .extracting(Document::id).containsExactly(scan.id());
    }

    @Test
    void aReadingBatchWithNothingPendingIsClosedEvenWithoutAList() {
        Document gone = pending("a/uno.pdf", OLMO_TEXT);
        docs.markWithdrawal(gone.withWithdrawal(Optional.of(clock.instant()), Optional.of(Actors.companyAdmin(company).userId())));

        classify(false).execute();

        assertThat(state()).isEqualTo(IntakeState.CLOSED);
        assertThat(intake.find(company, batch.id()).orElseThrow().closedAt()).contains(clock.instant());
    }

    @Test
    void anInReviewBatchIsClosedOnlyWhenNoDocumentIsPendingAndNoProposalIsOpen() {
        confirmed(OLMO, olmoId);
        Document d = pending("a/uno.pdf", OLMO_TEXT);
        classify(false).execute();
        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);

        classify(false).execute();
        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);

        docs.markWithdrawal(d.withWithdrawal(Optional.of(clock.instant()), Optional.of(Actors.companyAdmin(company).userId())));
        intake.proposals(company, batch.id()).forEach(p -> intake.save(p.reject(Actors.companyAdmin(company).userId(),
                clock.instant())));
        classify(false).execute();
        assertThat(state()).isEqualTo(IntakeState.CLOSED);
    }

    @Test
    void anInReviewBatchWithAnOpenProposalStaysOpenAlthoughNothingIsPending() {
        confirmed(OLMO, olmoId);
        Document d = pending("a/uno.pdf", OLMO_TEXT);
        classify(false).execute();
        docs.confirmIntake(company, d.id(), Optional.of(olmoId), Actors.companyAdmin(company).userId(), clock.instant());

        classify(false).execute();

        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
    }

    @Test
    void withoutAModelTheBatchStillFinishes() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", "Carta sin proyecto en el texto");

        classify(false).execute();

        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(intake.proposals(company, batch.id())).isEmpty();
    }

    @Test
    void aBatchOfAnotherCompanyIsClassifiedOnlyWithItsOwnDocumentsAndList() {
        confirmed(OLMO, olmoId);
        IntakeBatch otherBatch = new StartIntake(intake, orgs, ids, new MutableClock(), new InMemoryAuditLog())
                .execute(Actors.companyAdmin(other), other, IntakeChannel.PANEL).startReading();
        intake.save(otherBatch);
        Document mine = pending("a/uno.pdf", OLMO_TEXT);
        Document theirs = pending(otherBatch, "a/uno.pdf", OLMO_TEXT, "stub", DocumentStatus.READY);

        classify(false).execute();

        assertThat(intake.proposals(company, batch.id())).extracting(IntakeProposal::documentId)
                .containsOnly(mine.id());
        assertThat(intake.proposals(other, otherBatch.id())).isEmpty();
        assertThat(theirs.companyId()).isEqualTo(other);
    }

    @Test
    void aFailureWhileSavingADocumentLeavesItWithNoProposalsAndTheNextPassProposesItFully() {
        FailingOnce failing = new FailingOnce();
        batch = new StartIntake(failing, orgs, ids, new MutableClock(), new InMemoryAuditLog())
                .execute(Actors.companyAdmin(company), company, IntakeChannel.PANEL).startReading()
                .closeProjectList(Actors.companyAdmin(company).userId(), java.time.Instant.EPOCH);
        failing.save(batch);
        failing.save(new ProjectCandidate(company, batch.id(), OLMO, CandidateOrigin.IMPORTED, 0,
                DecisionState.CONFIRMED, Optional.of(olmoId)));
        Document caso = pending("a/caso.pdf", "FICHA DE CASO\nCaso 2024-342\nGoteras en " + OLMO);
        failing.armed = true;
        ClassifyIntake job = new ClassifyIntake(failing, docs, Optional.empty(), ids, new InstallationSettings("t", true),
                clock, progress);

        assertThatThrownBy(job::execute).isInstanceOf(IntakeClassificationFailed.class)
                .hasCauseInstanceOf(IllegalStateException.class);

        assertThat(failing.proposals(company, batch.id())).isEmpty();
        IntakeBatch failed = failing.find(company, batch.id()).orElseThrow();
        assertThat(failed.state()).isEqualTo(IntakeState.READING);
        assertThat(failed.classification().failure().map(ClassificationFailure::kind))
                .contains(ClassificationFailureKind.ERROR);

        failing.save(failed.retryClassification());
        job.execute();

        assertThat(failing.proposals(company, batch.id())).extracting(IntakeProposal::kind)
                .containsExactlyInAnyOrder(ProposalKind.PROJECT, ProposalKind.CASE_MARK);
        assertThat(failing.proposals(company, batch.id())).extracting(IntakeProposal::documentId).containsOnly(caso.id());
    }

    private static final String NO_PROJECT_BODY = "Acta de la junta\nIncluye una derrama de 1.200 euros acordada el 12 de marzo de 2024 para el "
            + "arreglo del tejado del bloque segundo con la empresa constructora local";

    @Test
    void documentsWithNoProjectProposalAreComparedAmongThemselvesAndAScanOfOneGetsSameAsScan() {
        confirmed(OLMO, olmoId);
        Document original = pending(batch, "a/acta.pdf", NO_PROJECT_BODY, "pdfbox", DocumentStatus.READY);
        Document scan = pending(batch, "a/acta-escaneada.pdf", NO_PROJECT_BODY, "unlimited-ocr-2", DocumentStatus.READY);

        classify(false).execute();

        assertThat(proposals(ProposalKind.PROJECT)).isEmpty();
        IntakeProposal p = proposals(ProposalKind.SAME_AS_SCAN).get(0);
        assertThat(p.documentId()).isEqualTo(scan.id());
        assertThat(p.targetDocumentId()).contains(original.id());
    }

    @Test
    void anAmbiguousDocumentAndItsAmbiguousTwinAreExcludedFromDuplicates() {
        confirmed(OLMO, olmoId);
        confirmed(HAYA, hayaId);
        String ambiguous = "Informe general\nUna linea\nOtra linea\nObras en " + OLMO + " del bloque\nY tambien en " + HAYA
                + " del patio\n" + NO_PROJECT_BODY;
        pending(batch, "a/acta.pdf", ambiguous, "pdfbox", DocumentStatus.READY);
        pending(batch, "a/acta-escaneada.pdf", ambiguous, "unlimited-ocr-2", DocumentStatus.READY);

        classify(false).execute();

        assertThat(proposals(ProposalKind.PROJECT)).hasSize(4).allMatch(p -> p.confidence() == ProposalConfidence.LOW);
        assertThat(proposals(ProposalKind.SAME_AS_SCAN)).isEmpty();
        assertThat(proposals(ProposalKind.SUPERSEDES)).isEmpty();
    }

    private static final String LONG_BODY = NO_PROJECT_BODY + ". Se aprueba el presupuesto de 8.400 euros el 3 de junio de 2024 "
            + "para la sustitucion de la caldera central, la revision de los bajantes del patio interior, la pintura de la escalera "
            + "y el cambio de las luminarias del portal, con la empresa de mantenimiento habitual y un plazo de ejecucion de tres meses";

    @Test
    void aDocumentWithoutProjectIsNeverComparedWithOneOfAProposedProject() {
        confirmed(OLMO, olmoId);
        String withProject = OLMO_TEXT + "\n" + LONG_BODY;
        // control: el mismo par, comparado en un solo grupo, sí es una pareja de escaneo
        assertThat(DuplicateFinder.find(List.of(new DuplicateFinder.Candidate("a", "", false, LONG_BODY),
                new DuplicateFinder.Candidate("b", "", true, withProject)))).extracting(DuplicateFinder.Duplicate::kind)
                .containsExactly(ProposalKind.SAME_AS_SCAN);
        pending(batch, "a/acta.pdf", LONG_BODY, "pdfbox", DocumentStatus.READY);
        pending(batch, "a/acta-escaneada.pdf", withProject, "unlimited-ocr-2", DocumentStatus.READY);

        classify(false).execute();

        assertThat(proposals(ProposalKind.PROJECT)).hasSize(1);
        assertThat(proposals(ProposalKind.SAME_AS_SCAN)).isEmpty();
    }

    @Test
    void theSamePairInsideOneProposedProjectIsProposedAsSameAsScan() {
        confirmed(OLMO, olmoId);
        String withProject = OLMO_TEXT + "\n" + LONG_BODY;
        pending(batch, "a/acta.pdf", withProject, "pdfbox", DocumentStatus.READY);
        pending(batch, "a/acta-escaneada.pdf", withProject, "unlimited-ocr-2", DocumentStatus.READY);

        classify(false).execute();

        assertThat(proposals(ProposalKind.SAME_AS_SCAN)).hasSize(1);
    }

    private static final String NO_RULE_MATCH = "Carta sin proyecto en el texto";

    @Test
    void anErrorWhileClassifyingMarksTheBatchFailedAndIsRethrownWithItsId() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", NO_RULE_MATCH);
        modelError = new OutOfMemoryError("sin memoria");

        assertThatThrownBy(classify(true)::execute).isInstanceOf(IntakeClassificationFailed.class)
                .hasMessageContaining(batch.id().value().toString()).hasCause(modelError);

        IntakeBatch failed = intake.find(company, batch.id()).orElseThrow();
        assertThat(failed.state()).isEqualTo(IntakeState.READING);
        assertThat(failed.classification()).isEqualTo(new ClassificationStatus(Optional.empty(),
                Optional.of(new ClassificationFailure(ClassificationFailureKind.OUT_OF_MEMORY, clock.instant()))));
        assertThat(progress.current(batch.id())).isEmpty();
    }

    @Test
    void anOrdinaryExceptionIsRecordedAsError() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", OLMO_TEXT);
        readFails = new IllegalStateException("la base se cae");

        assertThatThrownBy(classify(false)::execute).isInstanceOf(IntakeClassificationFailed.class).hasCause(readFails);

        assertThat(failure()).contains(new ClassificationFailure(ClassificationFailureKind.ERROR, clock.instant()));
    }

    @Test
    void aFailedBatchIsNotClassifiedAgainUntilRetried() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", OLMO_TEXT);
        intake.save(batch.failClassification(ClassificationFailureKind.ERROR, clock.instant()));

        classify(false).execute();

        assertThat(intake.proposals(company, batch.id())).isEmpty();
        assertThat(state()).isEqualTo(IntakeState.READING);

        intake.save(intake.find(company, batch.id()).orElseThrow().retryClassification());
        classify(false).execute();

        assertThat(proposals(ProposalKind.PROJECT)).hasSize(1);
        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
    }

    @Test
    void aFailureInOneBatchDoesNotKeepAnotherCompanyFromBeingClassifiedNextPass() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", NO_RULE_MATCH);
        IntakeBatch theirs = new StartIntake(intake, orgs, ids, new MutableClock(), new InMemoryAuditLog())
                .execute(Actors.companyAdmin(other), other, IntakeChannel.PANEL).startReading()
                .closeProjectList(Actors.companyAdmin(other).userId(), java.time.Instant.EPOCH);
        intake.save(theirs);
        intake.save(new ProjectCandidate(other, theirs.id(), OLMO, CandidateOrigin.IMPORTED, 0, DecisionState.CONFIRMED,
                Optional.of(Fixtures.project(orgs, other))));
        pending(theirs, "a/uno.pdf", OLMO_TEXT, "stub", DocumentStatus.READY);
        modelError = new OutOfMemoryError("sin memoria");
        ClassifyIntake job = classify(true);

        assertThatThrownBy(job::execute).isInstanceOf(IntakeClassificationFailed.class);
        assertThat(intake.proposals(other, theirs.id())).isEmpty();

        job.execute();

        assertThat(intake.proposals(other, theirs.id())).extracting(IntakeProposal::kind)
                .containsExactly(ProposalKind.PROJECT);
        assertThat(intake.find(other, theirs.id()).orElseThrow().state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(failure().map(ClassificationFailure::kind)).contains(ClassificationFailureKind.OUT_OF_MEMORY);
    }

    @Test
    void aStartedMarkFromAPreviousPassMarksTheBatchInterrupted() {
        confirmed(OLMO, olmoId);
        pending("a/uno.pdf", OLMO_TEXT);
        intake.save(batch.startClassification(java.time.Instant.EPOCH));
        java.time.Instant firstPass = clock.instant();

        classify(false).execute();
        clock.advance(java.time.Duration.ofMinutes(1));
        classify(false).execute();

        assertThat(intake.proposals(company, batch.id())).isEmpty();
        IntakeBatch interrupted = intake.find(company, batch.id()).orElseThrow();
        assertThat(interrupted.state()).isEqualTo(IntakeState.READING);
        assertThat(interrupted.classification()).isEqualTo(new ClassificationStatus(Optional.empty(),
                Optional.of(new ClassificationFailure(ClassificationFailureKind.INTERRUPTED, firstPass))));
    }

    /** Falla al mirar si un lote ya en revisión se puede cerrar: la clasificación ya había terminado. */
    private static final class FailingAfterReview extends InMemoryIntakeRepository {
        @Override
        public synchronized List<IntakeProposal> proposals(CompanyId companyId, IntakeBatchId batchId) {
            if (find(companyId, batchId).map(b -> b.state() == IntakeState.IN_REVIEW).orElse(false)) {
                throw new IllegalStateException("se cae al cerrar");
            }
            return super.proposals(companyId, batchId);
        }
    }

    @Test
    void aFailureAfterTheBatchIsInReviewDoesNotPutItBackToReading() {
        FailingAfterReview failing = new FailingAfterReview();
        batch = new StartIntake(failing, orgs, ids, new MutableClock(), new InMemoryAuditLog())
                .execute(Actors.companyAdmin(company), company, IntakeChannel.PANEL).startReading()
                .closeProjectList(Actors.companyAdmin(company).userId(), java.time.Instant.EPOCH);
        failing.save(batch);
        ClassifyIntake job = new ClassifyIntake(failing, docs, Optional.empty(), ids, new InstallationSettings("t", true),
                clock, progress);

        assertThatThrownBy(job::execute).isInstanceOf(IntakeClassificationFailed.class)
                .hasCauseInstanceOf(IllegalStateException.class);

        IntakeBatch after = failing.find(company, batch.id()).orElseThrow();
        assertThat(after.state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(after.classificationFailed()).isFalse();
    }

    /** La base no deja guardar el fallo: caída, o sin memoria otra vez. */
    private static final class RefusingFailures extends InMemoryIntakeRepository {
        boolean refuse = true;

        @Override
        public synchronized void save(IntakeBatch b) {
            if (refuse && b.classificationFailed()) {
                throw new IllegalStateException("la base no responde");
            }
            super.save(b);
        }
    }

    @Test
    void whenTheFailureCannotBeSavedItIsSuppressedAndTheNextPassMarksTheBatchInterrupted() {
        RefusingFailures refusing = new RefusingFailures();
        batch = new StartIntake(refusing, orgs, ids, new MutableClock(), new InMemoryAuditLog())
                .execute(Actors.companyAdmin(company), company, IntakeChannel.PANEL).startReading()
                .closeProjectList(Actors.companyAdmin(company).userId(), java.time.Instant.EPOCH);
        refusing.save(batch);
        refusing.save(new ProjectCandidate(company, batch.id(), OLMO, CandidateOrigin.IMPORTED, 0,
                DecisionState.CONFIRMED, Optional.of(olmoId)));
        pending("a/uno.pdf", NO_RULE_MATCH);
        modelError = new OutOfMemoryError("sin memoria");
        ClassifyIntake job = new ClassifyIntake(refusing, docs, Optional.of(model), ids,
                new InstallationSettings("t", true), clock, progress);

        assertThatThrownBy(job::execute).isInstanceOf(IntakeClassificationFailed.class).hasCause(modelError)
                .satisfies(e -> assertThat(e.getSuppressed()).singleElement()
                        .isInstanceOf(IllegalStateException.class));
        refusing.refuse = false;
        job.execute();

        assertThat(refusing.find(company, batch.id()).orElseThrow().classification().failure()
                .map(ClassificationFailure::kind)).contains(ClassificationFailureKind.INTERRUPTED);
    }

    @Test
    void progressGoesThroughTheStagesAndIsGoneWhenFinished() {
        List<String> steps = new ArrayList<>();
        ClassificationProgress recording = new ClassificationProgress() {
            @Override
            public void advance(IntakeBatchId id, Stage stage, int done, int total, java.time.Instant now) {
                steps.add(stage + " " + done + "/" + total);
                super.advance(id, stage, done, total, now);
            }
        };
        confirmed(OLMO, olmoId);
        pending("a/caso.pdf", "FICHA DE CASO\nCaso 2024-342\nGoteras en " + OLMO);
        pending("a/carta.pdf", OLMO_TEXT + "\nVer el Caso 2024-342 abierto.");

        new ClassifyIntake(intake, docs, Optional.empty(), ids, new InstallationSettings("t", reader), clock, recording)
                .execute();

        assertThat(steps).containsExactly("PROPOSALS 0/2", "PROPOSALS 2/2", "CASE_LINKS 0/2", "CASE_LINKS 2/2",
                "DUPLICATES 0/1", "DUPLICATES 1/1");
        assertThat(recording.current(batch.id())).isEmpty();
        assertThat(state()).isEqualTo(IntakeState.IN_REVIEW);
    }
}
