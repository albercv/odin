package com.e2d.odin.application.intake;

import com.e2d.odin.domain.intake.IntakeBatchId;
import com.e2d.odin.domain.shared.CompanyId;

/** La clasificación de un lote falló: el lote queda marcado y el planificador lo registra con su causa. */
public class IntakeClassificationFailed extends RuntimeException {

    public IntakeClassificationFailed(IntakeBatchId batch, CompanyId company, Throwable cause) {
        super("Falló la clasificación del lote " + batch.value() + " de la empresa " + company.value(), cause);
    }
}
