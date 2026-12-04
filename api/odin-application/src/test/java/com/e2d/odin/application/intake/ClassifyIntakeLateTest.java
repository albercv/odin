package com.e2d.odin.application.intake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.e2d.odin.application.fake.Actors;
import com.e2d.odin.application.fake.Fixtures;
import com.e2d.odin.application.fake.InMemoryAuditLog;
import com.e2d.odin.application.fake.InMemoryDocumentRepository;
import com.e2d.odin.application.fake.InMemoryIntakeRepository;
import com.e2d.odin.application.fake.InMemoryOrganizationRepository;
import com.e2d.odin.application.fake.MutableClock;
import com.e2d.odin.application.fake.SequenceIdGenerator;
import com.e2d.odin.application.port.ClassifiedDocument;
import com.e2d.odin.application.port.IntakeDocument;
import com.e2d.odin.application.shared.InstallationSettings;
import com.e2d.odin.domain.document.Document;
import com.e2d.odin.domain.document.DocumentPage;
import com.e2d.odin.domain.document.DocumentStatus;
import com.e2d.odin.domain.intake.CandidateOrigin;
import com.e2d.odin.domain.intake.ClassificationFailure;
import com.e2d.odin.domain.intake.ClassificationFailureKind;
import com.e2d.odin.domain.intake.ClassificationStatus;
import com.e2d.odin.domain.intake.DecisionState;
import com.e2d.odin.domain.intake.IntakeBatch;
import com.e2d.odin.domain.intake.IntakeBatchId;
import com.e2d.odin.domain.intake.IntakeChannel;
import com.e2d.odin.domain.intake.IntakeProposal;
import com.e2d.odin.domain.intake.IntakeState;
import com.e2d.odin.domain.intake.ProjectCandidate;
import com.e2d.odin.domain.intake.ProposalConfidence;
import com.e2d.odin.domain.intake.ProposalKind;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.DocumentId;
import com.e2d.odin.domain.shared.ProjectId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Encargo 39: la pasada tardía. Con la lista terminada sin esperar a los escaneos, cada escaneo que el lector lee
 * después de clasificar se clasifica en revisión, leyendo solo él y sus parejas, y solo se propone sobre lo pendiente.
 */
class ClassifyIntakeLateTest {

    private static final String OLMO = "Calle Olmo 24";
    private static final String HEADER = "Comunidad: Comunidad de Propietarios " + OLMO;
    private static final String BODY = "Acta de la junta\nIncluye una derrama de 1.200 euros acordada el 12 de marzo de 2024 "
            + "para el arreglo del tejado del bloque segundo con la empresa constructora local. Se aprueba el presupuesto "
            + "de 8.400 euros el 3 de junio de 2024 para la sustitucion de la caldera central, la revision de los bajantes "
            + "del patio interior, la pintura de la escalera y el cambio de las luminarias del portal";
    private static final String CARD = "FICHA DE CASO\nCaso 2024-342\nGoteras en " + OLMO;

    private final InMemoryOrganizationRepository orgs = new InMemoryOrganizationRepository();
    private RuntimeException lateReadFails;
    private final InMemoryDocumentRepository docs = new InMemoryDocumentRepository() {
        @Override
        public List<IntakeDocument> intakeLateDocuments(CompanyId c, IntakeBatchId b, long afterSeq, int limit) {
            if (lateReadFails != null) {
                throw lateReadFails;
            }
            return super.intakeLateDocuments(c, b, afterSeq, limit);
        }
    };
    private final CountingIntake intake = new CountingIntake(docs);
    private final SequenceIdGenerator ids = new SequenceIdGenerator();
    private final MutableClock clock = new MutableClock();
    private final ClassificationProgress progress = new ClassificationProgress();
    private final CompanyId company = Fixtures.company(orgs);
    private IntakeBatch batch;
    private ProjectId olmoId;

    /** Cuenta lo que se escribe en la bandeja. */
    private static final class CountingIntake extends InMemoryIntakeRepository {
        int writes;

        CountingIntake(InMemoryDocumentRepository docs) {
            super(docs);
        }

        @Override
        public synchronized void save(IntakeBatch b) {
            writes++;
            super.save(b);
        }

        @Override
        public synchronized void save(IntakeProposal p) {
            writes++;
            super.save(p);
        }

        @Override
        public synchronized void saveClassification(CompanyId c, IntakeBatchId b, Map<DocumentId, String> types,
                List<List<IntakeProposal>> groups, List<ClassifiedDocument> rows) {
            writes++;
            super.saveClassification(c, b, types, groups, rows);
        }
    }

    /** Un lote en lectura con Calle Olmo 24 confirmado y la lista terminada sin esperar a los escaneos. */
    @BeforeEach
    void readingBatchWithItsListClosed() {
        olmoId = Fixtures.project(orgs, company);
        batch = new StartIntake(intake, orgs, ids, new MutableClock(), new InMemoryAuditLog())
                .execute(Actors.companyAdmin(company), company, IntakeChannel.PANEL).startReading()
                .closeProjectList(Actors.companyAdmin(company).userId(), java.time.Instant.EPOCH);
        intake.save(batch);
        intake.save(new ProjectCandidate(company, batch.id(), OLMO, CandidateOrigin.IMPORTED, 0, DecisionState.CONFIRMED,
                Optional.of(olmoId)));
    }

    private void classify() {
        new ClassifyIntake(intake, docs, Optional.empty(), ids, new InstallationSettings("t", true), clock, progress)
                .execute();
    }

    private Document read(String path, String text) {
        Document d = Fixtures.document(docs, company, DocumentStatus.READY).withIntake(batch.id(), path);
        docs.save(d);
        docs.replacePages(d.id(), List.of(new DocumentPage(d.id(), 1, text, "pdfbox", "1")));
        return d;
    }

    private Document unreadScan(String path) {
        Document d = Fixtures.document(docs, company, DocumentStatus.PENDING_READER).withIntake(batch.id(), path);
        docs.save(d);
        return d;
    }

    /** El lector termina un escaneo: ya tiene texto. */
    private void readerReads(Document scan, String text) {
        docs.replacePages(scan.id(), List.of(new DocumentPage(scan.id(), 1, text, "unlimited-ocr-2", "1")));
        docs.save(docs.get(scan.id()).orElseThrow().markReady(true, List.of()));
    }

    private void place(Document d) {
        docs.confirmIntake(company, d.id(), Optional.of(olmoId), Actors.companyAdmin(company).userId(), clock.instant());
    }

    private IntakeBatch stored() {
        return intake.find(company, batch.id()).orElseThrow();
    }

    private List<IntakeProposal> proposals(ProposalKind kind) {
        return intake.proposals(company, batch.id()).stream().filter(p -> p.kind() == kind).toList();
    }

    @Test
    void aScanReadAfterClassifyingGetsItsProposalsReadingOnlyItAndItsPairs() {
        Document original = read("olmo/acta.pdf", HEADER + "\n" + BODY);
        Document other = read("olmo/carta.pdf", HEADER + "\nCarta al administrador sobre la limpieza del portal");
        Document loose = read("sueltos/nota.pdf", "Nota suelta sin comunidad");
        Document scan = unreadScan("olmo/acta-escaneada.pdf");
        classify();
        assertThat(stored().state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(proposals(ProposalKind.SAME_AS_SCAN)).isEmpty();

        readerReads(scan, HEADER + "\n" + BODY);
        docs.textsRead.clear();
        classify();

        assertThat(proposals(ProposalKind.PROJECT)).filteredOn(p -> p.documentId().equals(scan.id())).singleElement()
                .satisfies(p -> {
                    assertThat(p.targetProjectId()).contains(olmoId);
                    assertThat(p.confidence()).isEqualTo(ProposalConfidence.HIGH);
                });
        assertThat(proposals(ProposalKind.SAME_AS_SCAN)).singleElement().satisfies(p -> {
            assertThat(p.documentId()).isEqualTo(scan.id());
            assertThat(p.targetDocumentId()).contains(original.id());
        });
        assertThat(docs.textsRead).contains(scan.id()).doesNotContain(other.id(), loose.id())
                .containsOnly(scan.id(), original.id());
        assertThat(stored().classification()).isEqualTo(ClassificationStatus.NONE);
        assertThat(stored().state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(progress.current(batch.id())).isEmpty();
    }

    @Test
    void aLateScanWhoseOriginalIsAlreadyPlacedIsProposedSameAsScan() {
        Document original = read("sueltos/acta.pdf", BODY); // sin comunidad: grupo "" en la primera pasada
        Document scan = unreadScan("olmo/acta-escaneada.pdf");
        classify();
        place(original);

        readerReads(scan, HEADER + "\n" + BODY);
        classify();

        assertThat(proposals(ProposalKind.SAME_AS_SCAN)).singleElement().satisfies(p -> {
            assertThat(p.documentId()).isEqualTo(scan.id());
            assertThat(p.targetDocumentId()).contains(original.id());
        });
        assertThat(intake.proposals(company, batch.id())).extracting(IntakeProposal::documentId)
                .doesNotContain(original.id());
    }

    @Test
    void aDocumentWithNoProposalsIsNotClassifiedAgain() {
        Document letter = read("a/carta.pdf", "Hola, esto es una carta");
        read("a/acta.pdf", HEADER + "\n" + BODY);
        classify();
        assertThat(intake.proposals(company, batch.id())).extracting(IntakeProposal::documentId)
                .doesNotContain(letter.id());
        int writes = intake.writes;
        docs.textsRead.clear();

        classify();
        classify();

        assertThat(intake.writes).isEqualTo(writes);
        assertThat(docs.textsRead).isEmpty();
        assertThat(stored().state()).isEqualTo(IntakeState.IN_REVIEW);
    }

    @Test
    void aLateCaseCardLinksPendingDocumentsThatCiteItButNotPlacedOnes() {
        Document citing = read("olmo/correo.pdf", HEADER + "\nVer el Caso 2024-342 abierto.");
        Document placed = read("olmo/presupuesto.pdf", HEADER + "\nPresupuesto de pintura por el caso 2024-342 de goteras");
        Document card = unreadScan("olmo/ficha.pdf");
        classify();
        place(placed);

        readerReads(card, CARD);
        classify();

        assertThat(proposals(ProposalKind.CASE_MARK)).extracting(IntakeProposal::documentId).containsExactly(card.id());
        assertThat(proposals(ProposalKind.CASE_LINK)).singleElement().satisfies(p -> {
            assertThat(p.documentId()).isEqualTo(citing.id());
            assertThat(p.targetDocumentId()).contains(card.id());
            assertThat(p.caseNumber()).contains("2024-342");
        });
    }

    @Test
    void aLateDocumentCitingACaseLinksToTheCardOfItsProject() {
        Document card = read("olmo/ficha.pdf", CARD);
        Document scan = unreadScan("olmo/correo-escaneado.pdf");
        classify();

        readerReads(scan, HEADER + "\nVer el Caso 2024-342 abierto.");
        classify();

        assertThat(proposals(ProposalKind.CASE_LINK)).singleElement().satisfies(p -> {
            assertThat(p.documentId()).isEqualTo(scan.id());
            assertThat(p.targetDocumentId()).contains(card.id());
        });
    }

    /** Un lote clasificado antes de V37: ya en revisión y sin ninguna fila. */
    private void classifiedBeforeRowsExisted() {
        intake.save(batch.finishReading());
    }

    @Test
    void aLateScanInABatchClassifiedBeforeRowsExistedIsProposedSameAsScanOfItsPlacedOriginal() {
        Document original = read("olmo/acta.pdf", HEADER + "\n" + BODY);
        place(original);
        Document scan = unreadScan("olmo/acta-escaneada.pdf");
        classifiedBeforeRowsExisted();
        int writes = intake.writes;
        classify();
        assertThat(intake.writes).isEqualTo(writes); // sin tardíos no se escribe nada
        assertThat(intake.classifiedRows()).isEmpty();

        readerReads(scan, HEADER + "\n" + BODY);
        classify();

        assertThat(proposals(ProposalKind.SAME_AS_SCAN)).singleElement().satisfies(p -> {
            assertThat(p.documentId()).isEqualTo(scan.id());
            assertThat(p.targetDocumentId()).contains(original.id());
        });
        assertThat(intake.proposals(company, batch.id())).extracting(IntakeProposal::documentId)
                .doesNotContain(original.id());
        assertThat(intake.classifiedRows()).extracting(ClassifiedDocument::id)
                .containsExactlyInAnyOrder(original.id(), scan.id());
    }

    @Test
    void aLateDocumentInABatchClassifiedBeforeRowsExistedLinksToItsPlacedCaseCard() {
        Document card = read("olmo/ficha.pdf", CARD);
        place(card);
        Document scan = unreadScan("olmo/correo-escaneado.pdf");
        classifiedBeforeRowsExisted();

        readerReads(scan, HEADER + "\nVer el Caso 2024-342 abierto.");
        classify();

        assertThat(proposals(ProposalKind.CASE_LINK)).singleElement().satisfies(p -> {
            assertThat(p.documentId()).isEqualTo(scan.id());
            assertThat(p.targetDocumentId()).contains(card.id());
        });
    }

    @Test
    void thePlacedDocumentsOfABatchClassifiedBeforeRowsExistedGetTheirRowOnlyOnce() {
        Document original = read("olmo/acta.pdf", HEADER + "\n" + BODY);
        place(original);
        Document scan = unreadScan("olmo/acta-escaneada.pdf");
        Document note = unreadScan("sueltos/nota.pdf");
        classifiedBeforeRowsExisted();
        readerReads(scan, HEADER + "\n" + BODY);
        classify();
        docs.textsRead.clear();

        readerReads(note, "Nota suelta sin comunidad");
        classify();

        assertThat(docs.textsRead).containsOnly(note.id());
        assertThat(intake.classifiedRows()).extracting(ClassifiedDocument::id)
                .containsExactlyInAnyOrder(original.id(), scan.id(), note.id());
    }

    @Test
    void aFailingLatePassMarksTheInReviewBatchFailedAndRetryClassifiesIt() {
        read("olmo/acta.pdf", HEADER + "\n" + BODY);
        Document scan = unreadScan("olmo/acta-escaneada.pdf");
        classify();
        readerReads(scan, HEADER + "\n" + BODY);
        lateReadFails = new IllegalStateException("la base se cae");

        assertThatThrownBy(this::classify).isInstanceOf(IntakeClassificationFailed.class).hasCause(lateReadFails);

        assertThat(stored().state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(stored().classification().failure())
                .contains(new ClassificationFailure(ClassificationFailureKind.ERROR, clock.instant()));
        assertThat(progress.current(batch.id())).isEmpty();
        lateReadFails = null;
        classify();
        assertThat(intake.proposals(company, batch.id())).extracting(IntakeProposal::documentId)
                .doesNotContain(scan.id());

        new RetryIntakeClassification(intake, new InMemoryAuditLog()).execute(Actors.companyAdmin(company), company,
                batch.id());
        classify();

        assertThat(proposals(ProposalKind.SAME_AS_SCAN)).extracting(IntakeProposal::documentId).containsExactly(scan.id());
        assertThat(stored().classification()).isEqualTo(ClassificationStatus.NONE);
    }

    @Test
    void aStartedMarkInReviewMarksItInterrupted() {
        read("olmo/acta.pdf", HEADER + "\n" + BODY);
        classify();
        intake.save(stored().startClassification(java.time.Instant.EPOCH));
        java.time.Instant now = clock.instant();

        classify();

        assertThat(stored().state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(stored().classification()).isEqualTo(new ClassificationStatus(Optional.empty(),
                Optional.of(new ClassificationFailure(ClassificationFailureKind.INTERRUPTED, now))));
    }
}
