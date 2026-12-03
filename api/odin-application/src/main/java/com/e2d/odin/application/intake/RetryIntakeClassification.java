package com.e2d.odin.application.intake;

import com.e2d.odin.application.audit.AuditSupport;
import com.e2d.odin.application.port.AuditLog;
import com.e2d.odin.application.port.IntakeRepository;
import com.e2d.odin.domain.audit.AuditAction;
import com.e2d.odin.domain.audit.AuditEntry;
import com.e2d.odin.domain.identity.Actor;
import com.e2d.odin.domain.intake.IntakeBatch;
import com.e2d.odin.domain.intake.IntakeBatchId;
import com.e2d.odin.domain.shared.CompanyId;

/** «Reintentar»: el administrador borra el fallo de la clasificación y la siguiente pasada la vuelve a hacer. */
public class RetryIntakeClassification {

    private final IntakeRepository intake;
    private final AuditLog audit;

    public RetryIntakeClassification(IntakeRepository intake, AuditLog audit) {
        this.intake = intake;
        this.audit = audit;
    }

    public IntakeBatch execute(Actor actor, CompanyId companyId, IntakeBatchId batchId) {
        IntakeBatch retried = IntakeBatches.require(intake, actor, companyId, batchId).retryClassification();
        intake.save(retried);
        audit.record(AuditSupport.onIntake(AuditEntry.by(actor, AuditAction.INTAKE_CLASSIFICATION_RETRIED), companyId,
                batchId));
        return retried;
    }
}
