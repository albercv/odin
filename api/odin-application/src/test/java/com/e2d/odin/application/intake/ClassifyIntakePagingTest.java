package com.e2d.odin.application.intake;

import static org.assertj.core.api.Assertions.assertThat;

import com.e2d.odin.application.fake.Actors;
import com.e2d.odin.application.fake.Fixtures;
import com.e2d.odin.application.fake.InMemoryAuditLog;
import com.e2d.odin.application.fake.InMemoryDocumentRepository;
import com.e2d.odin.application.fake.InMemoryIntakeRepository;
import com.e2d.odin.application.fake.InMemoryOrganizationRepository;
import com.e2d.odin.application.fake.MutableClock;
import com.e2d.odin.application.fake.SequenceIdGenerator;
import com.e2d.odin.application.shared.InstallationSettings;
import com.e2d.odin.domain.document.Document;
import com.e2d.odin.domain.document.DocumentPage;
import com.e2d.odin.domain.document.DocumentStatus;
import com.e2d.odin.domain.intake.CandidateOrigin;
import com.e2d.odin.domain.intake.DecisionState;
import com.e2d.odin.domain.intake.IntakeBatch;
import com.e2d.odin.domain.intake.IntakeChannel;
import com.e2d.odin.domain.intake.IntakeProposal;
import com.e2d.odin.domain.intake.IntakeState;
import com.e2d.odin.domain.intake.ProjectCandidate;
import com.e2d.odin.domain.intake.ProposalKind;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.DocumentId;
import com.e2d.odin.domain.shared.ProjectId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Encargo 37: clasificar por tandas no cambia ninguna propuesta ni lee más textos de la cuenta. */
class ClassifyIntakePagingTest {

    private static final String OLMO = "Calle Olmo 24";
    private static final String HAYA = "Calle Haya 2";
    private static final String BODY = "Acta de la junta\nIncluye una derrama de 1.200 euros acordada el 12 de marzo de 2024 "
            + "para el arreglo del tejado del bloque segundo con la empresa constructora local y la revision de los bajantes "
            + "del patio interior, la pintura de la escalera y el cambio de las luminarias del portal";
    private static final String POLICY = "Póliza de seguro POL-2024-0001 de la comunidad. Prima anual de 800 euros "
            + "con vencimiento el 1 de enero de 2025 y cobertura de daños por agua en las zonas comunes del edificio";

    /** Un lote con un poco de todo: alta, ambigua, sin proyecto, ficha y cita, escaneo, versión y pólizas repetidas. */
    private static Map<String, String> archive() {
        Map<String, String> texts = new java.util.LinkedHashMap<>();
        texts.put("olmo/acta.pdf", "Comunidad: Comunidad de Propietarios " + OLMO + "\n" + BODY);
        texts.put("olmo/acta-escaneada.pdf", "Comunidad: Comunidad de Propietarios " + OLMO + "\n" + BODY);
        texts.put("olmo/ficha.pdf", "FICHA DE CASO\nCaso 2024-342\nGoteras en " + OLMO);
        texts.put("olmo/correo.pdf", "Comunidad: Comunidad de Propietarios " + OLMO + "\nRespuesta sobre el caso 2024-342");
        texts.put("olmo/poliza.pdf", "Comunidad: Comunidad de Propietarios " + OLMO + "\n" + POLICY);
        texts.put("olmo/poliza-copia.pdf", "Comunidad: Comunidad de Propietarios " + OLMO + "\n" + POLICY + " anexo");
        texts.put("olmo/poliza-nueva.pdf", "Comunidad: Comunidad de Propietarios " + OLMO + "\nPóliza POL-2025-0002, que "
                + "sustituye a la póliza nº POL-2024-0001. Prima anual de 900 euros");
        texts.put("mezcla/informe.pdf", "Informe general\nObras en " + OLMO + " del bloque\nY tambien en " + HAYA
                + " del patio\n" + BODY);
        texts.put("sueltos/acta.pdf", BODY + " de 2023");
        texts.put("sueltos/acta-escaneada.pdf", BODY + " de 2023");
        texts.put("haya/acta-2024.pdf", "Comunidad: Comunidad de Propietarios " + HAYA + "\n" + BODY + " el 3 de junio de 2024");
        texts.put("haya/acta-2025.pdf", "Comunidad: Comunidad de Propietarios " + HAYA + "\n" + BODY + " el 3 de junio de 2025");
        return texts;
    }

    private final InMemoryOrganizationRepository orgs = new InMemoryOrganizationRepository();
    private final InMemoryDocumentRepository docs = new InMemoryDocumentRepository();
    private final InMemoryIntakeRepository intake = new InMemoryIntakeRepository(docs);
    private final SequenceIdGenerator ids = new SequenceIdGenerator();
    private final CompanyId company = Fixtures.company(orgs);
    private final Map<DocumentId, String> paths = new HashMap<>();
    private final Map<ProjectId, String> projects = new HashMap<>();
    private IntakeBatch batch;

    private void load() {
        batch = new StartIntake(intake, orgs, ids, new MutableClock(), new InMemoryAuditLog())
                .execute(Actors.companyAdmin(company), company, IntakeChannel.PANEL).startReading();
        confirm(OLMO, Fixtures.project(orgs, company));
        confirm(HAYA, Fixtures.project(orgs, company));
        batch = batch.closeProjectList(Actors.companyAdmin(company).userId(), java.time.Instant.EPOCH);
        intake.save(batch);
        archive().forEach((path, text) -> {
            boolean scan = path.contains("escaneada");
            Document d = Fixtures.document(docs, company, DocumentStatus.READY).withIntake(batch.id(), path);
            docs.save(d);
            docs.replacePages(d.id(), List.of(new DocumentPage(d.id(), 1, text, scan ? "unlimited-ocr-2" : "pdfbox", "1")));
            paths.put(d.id(), path);
        });
    }

    private void confirm(String name, ProjectId project) {
        projects.put(project, name);
        intake.save(new ProjectCandidate(company, batch.id(), name, CandidateOrigin.IMPORTED, 0, DecisionState.CONFIRMED,
                Optional.of(project)));
    }

    private Set<String> classifiedWithPageSize(int pageSize) {
        load();
        return classify(pageSize);
    }

    private Set<String> classify(int pageSize) {
        new ClassifyIntake(intake, docs, Optional.empty(), ids, new InstallationSettings("t", false), new MutableClock(),
                pageSize, new ClassificationProgress()).execute();
        assertThat(intake.find(company, batch.id()).orElseThrow().state()).isNotEqualTo(IntakeState.READING);
        return intake.proposals(company, batch.id()).stream().map(this::describe).collect(Collectors.toSet());
    }

    private String describe(IntakeProposal p) {
        return String.join("|", paths.get(p.documentId()), p.kind().name(),
                p.targetDocumentId().map(paths::get).orElse(""), p.targetProjectId().map(projects::get).orElse(""),
                p.caseNumber().orElse(""), p.confidence().name(), p.source().name(), p.reason());
    }

    @Test
    void theArchiveGivesEveryKindOfProposal() {
        Set<String> all = classifiedWithPageSize(100);
        assertThat(all.stream().map(s -> s.split("\\|")[1]).collect(Collectors.toSet())).contains(
                ProposalKind.PROJECT.name(), ProposalKind.CASE_MARK.name(), ProposalKind.CASE_LINK.name(),
                ProposalKind.SAME_AS_SCAN.name(), ProposalKind.SUPERSEDES.name());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void theProposalsAreTheSameWithAnyPageSize(int pageSize) {
        Set<String> whole = new ClassifyIntakePagingTest().classifiedWithPageSize(100);

        assertThat(classifiedWithPageSize(pageSize)).isEqualTo(whole);
    }

    /**
     * Encargo 39: un lote que ya estaba en revisión antes de V37 no tiene filas. La primera pasada tardía lo recorre
     * entero, con enlaces y duplicados leídos de las filas, y da lo mismo que la primera pasada.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void anInReviewBatchWithoutRowsGetsTheSameProposalsFromTheLatePass(int pageSize) {
        Set<String> whole = new ClassifyIntakePagingTest().classifiedWithPageSize(100);
        load();
        batch = batch.finishReading();
        intake.save(batch);

        assertThat(classify(pageSize)).isEqualTo(whole);
        assertThat(intake.find(company, batch.id()).orElseThrow().state()).isEqualTo(IntakeState.IN_REVIEW);
        assertThat(docs.largestIntakeRead).isLessThanOrEqualTo(pageSize);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void theRepositoryNeverReturnsMoreTextsThanAPage(int pageSize) {
        classifiedWithPageSize(pageSize);

        assertThat(docs.largestIntakeRead).isPositive().isLessThanOrEqualTo(pageSize);
    }
}
