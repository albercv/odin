package com.e2d.odin.adapter.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import com.e2d.odin.application.port.ClassifiedDocument;
import com.e2d.odin.application.port.IntakeDocument;
import com.e2d.odin.domain.document.Document;
import com.e2d.odin.domain.document.DocumentPage;
import com.e2d.odin.domain.document.DocumentStatus;
import com.e2d.odin.domain.intake.DuplicateFinder;
import com.e2d.odin.domain.intake.IntakeBatch;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.ProjectId;
import com.e2d.odin.domain.shared.UserId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Encargo 39: la fila que la clasificación deja de cada documento y los documentos tardíos, los que aún no la tienen. */
class IntakeClassifiedDocumentIT extends AbstractPostgresIT {

    private static final String POLICY_TEXT = "Póliza POL-2025-0002, que sustituye a la póliza nº POL-2024-0001";

    private final PostgresIntakeRepository intake = new PostgresIntakeRepository(tx);
    private CompanyId company;
    private UserId user;
    private IntakeBatch batch;
    private ProjectId olmo;

    @BeforeEach
    void seed() {
        company = newCompany();
        user = newUser(company);
        batch = newIntakeBatch(company, user);
        olmo = newProject(company, "Calle Olmo 24");
    }

    private Document read(String title, String text) {
        Document d = newIntakeDocument(batch, user, title, DocumentStatus.READY);
        docs.replacePages(d.id(), List.of(new DocumentPage(d.id(), 1, text, "unlimited-ocr-2", "1")));
        return d;
    }

    private static ClassifiedDocument row(Document d, Optional<String> group, Optional<String> caseNumber, String text) {
        String id = d.id().value().toString();
        return new ClassifiedDocument(d.id(), group, caseNumber, true, Optional.of(DuplicateFinder.sign(id, true, text)),
                true);
    }

    private void save(ClassifiedDocument... rows) {
        intake.saveClassification(company, batch.id(), Map.of(), List.of(), List.of(rows));
    }

    @Test
    void aRowIsSavedOnceAndReadBackWithItsSignatureAndPolicies() {
        Document d = read("Póliza", POLICY_TEXT);
        ClassifiedDocument saved = row(d, Optional.of(olmo.value().toString()), Optional.of("2024-342"), POLICY_TEXT);

        save(saved);
        save(row(d, Optional.of(""), Optional.empty(), "otro texto"));

        assertThat(intake.classifiedGroup(company, batch.id(), olmo.value().toString())).singleElement().satisfies(r -> {
            assertThat(r.id()).isEqualTo(d.id());
            assertThat(r.group()).contains(olmo.value().toString());
            assertThat(r.caseNumber()).contains("2024-342");
            assertThat(r.scan()).isTrue();
            assertThat(r.pending()).isTrue();
            DuplicateFinder.Signature expected = saved.signature().orElseThrow();
            DuplicateFinder.Signature actual = r.signature().orElseThrow();
            assertThat(actual.id()).isEqualTo(expected.id());
            assertThat(actual.scan()).isTrue();
            assertThat(actual.minHash()).hasSize(64).containsExactly(expected.minHash());
            assertThat(actual.ownId()).isEqualTo(expected.ownId()).isPresent();
            assertThat(actual.replaced()).isEqualTo(expected.replaced()).isPresent();
        });
        assertThat(intake.classifiedGroup(company, batch.id(), "")).isEmpty();
        assertThat(intake.classifiedGroup(newCompany(), batch.id(), olmo.value().toString())).isEmpty();
    }

    @Test
    void aPlacedDocumentIsInTheGroupOfItsRealProjectAndAmbiguousOnesOnlyOnceTheyArePlaced() {
        ProjectId haya = newProject(company, "Calle Haya 2");
        Document proposedInOlmo = read("Uno", "uno");
        Document withoutProject = read("Dos", "dos");
        Document ambiguous = read("Tres", "tres");
        Document gone = read("Cuatro", "cuatro");
        save(row(proposedInOlmo, Optional.of(olmo.value().toString()), Optional.empty(), "uno"),
                row(withoutProject, Optional.of(""), Optional.empty(), "dos"),
                row(ambiguous, Optional.empty(), Optional.empty(), "tres"),
                row(gone, Optional.of(""), Optional.empty(), "cuatro"));
        docs.markWithdrawal(gone.withWithdrawal(Optional.of(NOW), Optional.of(user)));

        assertThat(intake.classifiedGroup(company, batch.id(), "")).extracting(ClassifiedDocument::id)
                .containsExactly(withoutProject.id());
        docs.confirmIntake(company, proposedInOlmo.id(), Optional.of(haya), user, NOW);
        docs.confirmIntake(company, ambiguous.id(), Optional.of(haya), user, NOW);
        docs.confirmIntake(company, withoutProject.id(), Optional.empty(), user, NOW);

        assertThat(intake.classifiedGroup(company, batch.id(), olmo.value().toString())).isEmpty();
        assertThat(intake.classifiedGroup(company, batch.id(), haya.value().toString()))
                .extracting(ClassifiedDocument::id, ClassifiedDocument::pending)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(proposedInOlmo.id(), false),
                        org.assertj.core.groups.Tuple.tuple(ambiguous.id(), false));
        assertThat(intake.classifiedGroup(company, batch.id(), "")).extracting(ClassifiedDocument::id)
                .containsExactly(withoutProject.id());
        assertThat(docs.intakeReadyDocuments(company, batch.id(), List.of(proposedInOlmo.id(), gone.id())))
                .extracting(IntakeDocument::id).containsExactly(proposedInOlmo.id());
    }

    @Test
    void lateDocumentsAreTheReadyPendingOnesWithoutARowInPagesByArrival() {
        Document classified = read("Clasificado", "uno");
        Document first = read("Tardío", "dos");
        Document second = read("Otro tardío", "tres");
        Document placed = read("Colocado", "cuatro");
        docs.confirmIntake(company, placed.id(), Optional.of(olmo), user, NOW);
        newIntakeDocument(batch, user, "Sin leer", DocumentStatus.PENDING_READER);
        save(row(classified, Optional.of(""), Optional.empty(), "uno"));

        assertThat(docs.intakeLateCount(company, batch.id())).isEqualTo(2);
        List<IntakeDocument> page = docs.intakeLateDocuments(company, batch.id(), 0, 1);
        assertThat(page).extracting(IntakeDocument::id).containsExactly(first.id());
        assertThat(page.getFirst().text()).isEqualTo("dos");
        assertThat(docs.intakeLateDocuments(company, batch.id(), page.getFirst().seq(), 10))
                .extracting(IntakeDocument::id).containsExactly(second.id());
        assertThat(docs.intakeLateCount(newCompany(), batch.id())).isZero();
        assertThat(docs.intakeLateDocuments(newCompany(), batch.id(), 0, 10)).isEmpty();
    }

    /** Un lote clasificado antes de V37: sus colocados se leen por tandas y su fila entra en el grupo de su proyecto. */
    @Test
    void placedDocumentsWithoutARowAreReadInPagesAndTheirRowJoinsTheirProject() {
        Document first = read("Colocado", "uno");
        Document second = read("Otro colocado", "dos");
        Document withRow = read("Colocado con fila", "tres");
        Document gone = read("Retirado", "cuatro");
        read("Pendiente", "cinco");
        for (Document d : List.of(first, second, withRow, gone)) {
            docs.confirmIntake(company, d.id(), Optional.of(olmo), user, NOW);
        }
        docs.markWithdrawal(gone.withWithdrawal(Optional.of(NOW), Optional.of(user)));
        save(row(withRow, Optional.of(""), Optional.empty(), "tres"));

        List<IntakeDocument> page = docs.intakePlacedWithoutRow(company, batch.id(), 0, 1);
        assertThat(page).extracting(IntakeDocument::id).containsExactly(first.id());
        assertThat(page.getFirst().text()).isEqualTo("uno");
        assertThat(docs.intakePlacedWithoutRow(company, batch.id(), page.getFirst().seq(), 10))
                .extracting(IntakeDocument::id).containsExactly(second.id());
        assertThat(docs.intakePlacedWithoutRow(newCompany(), batch.id(), 0, 10)).isEmpty();

        save(row(first, Optional.of(""), Optional.empty(), "uno"));
        assertThat(intake.classifiedGroup(company, batch.id(), olmo.value().toString()))
                .extracting(ClassifiedDocument::id, ClassifiedDocument::pending)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(first.id(), false),
                        org.assertj.core.groups.Tuple.tuple(withRow.id(), false));
        assertThat(docs.intakePlacedWithoutRow(company, batch.id(), 0, 10)).extracting(IntakeDocument::id)
                .containsExactly(second.id());
    }
}
