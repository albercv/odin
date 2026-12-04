package com.e2d.odin.application.intake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.e2d.odin.application.fake.Actors;
import com.e2d.odin.application.fake.Fixtures;
import com.e2d.odin.application.fake.InMemoryAuditLog;
import com.e2d.odin.application.fake.InMemoryIntakeRepository;
import com.e2d.odin.application.fake.InMemoryOrganizationRepository;
import com.e2d.odin.application.fake.MutableClock;
import com.e2d.odin.application.fake.SequenceIdGenerator;
import com.e2d.odin.domain.audit.AuditAction;
import com.e2d.odin.domain.audit.AuditEntry;
import com.e2d.odin.domain.identity.Actor;
import com.e2d.odin.domain.intake.ClassificationFailureKind;
import com.e2d.odin.domain.intake.ClassificationStatus;
import com.e2d.odin.domain.intake.IntakeBatch;
import com.e2d.odin.domain.intake.IntakeBatchId;
import com.e2d.odin.domain.intake.IntakeChannel;
import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.ConflictException;
import com.e2d.odin.domain.shared.ForbiddenException;
import com.e2d.odin.domain.shared.NotFoundException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RetryIntakeClassificationTest {

    private final InMemoryOrganizationRepository orgs = new InMemoryOrganizationRepository();
    private final InMemoryIntakeRepository intake = new InMemoryIntakeRepository();
    private final InMemoryAuditLog audit = new InMemoryAuditLog();
    private final MutableClock clock = new MutableClock();
    private final CompanyId company = Fixtures.company(orgs);
    private final Actor admin = Actors.companyAdmin(company);
    private final RetryIntakeClassification retry = new RetryIntakeClassification(intake, audit);
    private IntakeBatch batch;

    @BeforeEach
    void readingBatch() {
        batch = new StartIntake(intake, orgs, new SequenceIdGenerator(), clock, new InMemoryAuditLog())
                .execute(admin, company, IntakeChannel.PANEL).startReading()
                .closeProjectList(admin.userId(), clock.instant());
        intake.save(batch);
    }

    @Test
    void theAdminRetriesAFailedClassificationAndItIsRecorded() {
        intake.save(batch.failClassification(ClassificationFailureKind.OUT_OF_MEMORY, clock.instant()));

        IntakeBatch retried = retry.execute(admin, company, batch.id());

        assertThat(retried.classification()).isEqualTo(ClassificationStatus.NONE);
        assertThat(intake.find(company, batch.id()).orElseThrow().classificationFailed()).isFalse();
        assertThat(audit.entries).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo(AuditAction.INTAKE_CLASSIFICATION_RETRIED);
            assertThat(e.target()).contains(new AuditEntry.Target("INTAKE_BATCH", batch.id().value().toString(), null));
        });
    }

    @Test
    void aClassificationThatHasNotFailedIsAConflict() {
        assertThatThrownBy(() -> retry.execute(admin, company, batch.id())).isInstanceOf(ConflictException.class)
                .hasMessage("La clasificación no ha fallado");
        assertThat(audit.entries).isEmpty();
    }

    @Test
    void onlyTheAdminOfTheCompanyRetriesAndOnlyItsOwnBatches() {
        intake.save(batch.failClassification(ClassificationFailureKind.ERROR, clock.instant()));
        CompanyId other = Fixtures.company(orgs);

        for (Actor intruder : List.of(Actors.companyAdmin(other), Actors.worker(company))) {
            assertThatThrownBy(() -> retry.execute(intruder, company, batch.id())).isInstanceOf(ForbiddenException.class);
        }
        assertThatThrownBy(() -> retry.execute(Actors.companyAdmin(other), other, batch.id()))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> retry.execute(admin, company, new IntakeBatchId(UUID.randomUUID())))
                .isInstanceOf(NotFoundException.class);
        assertThat(intake.find(company, batch.id()).orElseThrow().classificationFailed()).isTrue();
    }
}
