package com.e2d.odin.domain.intake;

import com.e2d.odin.domain.shared.CompanyId;
import com.e2d.odin.domain.shared.ConflictException;
import com.e2d.odin.domain.shared.UserId;
import java.time.Instant;
import java.util.Optional;

/**
 * Máquina de estados del lote: OPEN, READING, IN_REVIEW y CLOSED, siempre en ese orden. La lista de proyectos se da
 * por terminada una vez, en lectura, con quién y cuándo: solo entonces se clasifica (spec 4.4).
 */
public record IntakeBatch(IntakeBatchId id, CompanyId companyId, UserId startedBy, IntakeChannel channel,
        IntakeState state, Instant createdAt, Optional<Instant> closedAt, Optional<UserId> closedBy, int alreadyThere, int discarded,
        Optional<UserId> projectListClosedBy, Optional<Instant> projectListClosedAt, ClassificationStatus classification) {

    public static IntakeBatch open(IntakeBatchId id, CompanyId companyId, UserId startedBy, IntakeChannel channel,
            Instant now) {
        return new IntakeBatch(id, companyId, startedBy, channel, IntakeState.OPEN, now, Optional.empty(), Optional.empty(), 0, 0,
                Optional.empty(), Optional.empty(), ClassificationStatus.NONE);
    }

    public boolean projectListClosed() {
        return projectListClosedAt.isPresent();
    }

    /** Termina la subida: empieza la lectura. */
    public IntakeBatch startReading() {
        return moveTo(IntakeState.OPEN, IntakeState.READING, Optional.empty(), Optional.empty());
    }

    /** Termina la lectura y la clasificación: queda a la espera de la persona. */
    public IntakeBatch finishReading() {
        return moveTo(IntakeState.READING, IntakeState.IN_REVIEW, Optional.empty(), Optional.empty());
    }

    /** Cierre automático: sin documentos pendientes ni propuestas por decidir. No lo hace nadie, así que no hay closedBy. */
    public IntakeBatch close(Instant now) {
        return moveTo(IntakeState.IN_REVIEW, IntakeState.CLOSED, Optional.of(now), Optional.empty());
    }

    /** Cierre del administrador. */
    public IntakeBatch close(UserId by, Instant now) {
        return moveTo(IntakeState.IN_REVIEW, IntakeState.CLOSED, Optional.of(now), Optional.of(by));
    }

    /** «Lista terminada»: el administrador ya no cambia la lista de proyectos y el lote se puede clasificar. */
    public IntakeBatch closeProjectList(UserId by, Instant now) {
        if (state != IntakeState.READING || projectListClosed()) {
            throw new ConflictException("La lista de proyectos ya está terminada o el lote no está en lectura");
        }
        return new IntakeBatch(id, companyId, startedBy, channel, state, createdAt, closedAt, closedBy, alreadyThere, discarded,
                Optional.of(by), Optional.of(now), classification);
    }

    public boolean classificationFailed() {
        return classification.failure().isPresent();
    }

    /**
     * Empieza una pasada de la clasificación, en lectura o, la tardía, en revisión (encargo 39): si la siguiente aún ve
     * la marca, esta no terminó.
     */
    public IntakeBatch startClassification(Instant now) {
        if (!classifiable() || classificationFailed()) {
            throw new ConflictException("La clasificación solo empieza en un lote en lectura o en revisión que no ha fallado");
        }
        return with(new ClassificationStatus(Optional.of(now), Optional.empty()));
    }

    /** Termina la pasada tardía: el lote sigue en revisión, sin marca. */
    public IntakeBatch endClassification() {
        return with(ClassificationStatus.NONE);
    }

    /** El lote sigue en su estado, con el fallo, y no se clasifica hasta que se reintente. */
    public IntakeBatch failClassification(ClassificationFailureKind kind, Instant now) {
        if (!classifiable()) {
            throw new ConflictException("Solo falla la clasificación de un lote en lectura o en revisión");
        }
        return with(new ClassificationStatus(Optional.empty(), Optional.of(new ClassificationFailure(kind, now))));
    }

    private boolean classifiable() {
        return state == IntakeState.READING || state == IntakeState.IN_REVIEW;
    }

    public IntakeBatch retryClassification() {
        if (!classificationFailed()) {
            throw new ConflictException("La clasificación no ha fallado");
        }
        return with(ClassificationStatus.NONE);
    }

    private IntakeBatch with(ClassificationStatus status) {
        return new IntakeBatch(id, companyId, startedBy, channel, state, createdAt, closedAt, closedBy, alreadyThere, discarded,
                projectListClosedBy, projectListClosedAt, status);
    }

    /** Al cambiar de estado no queda nada de la clasificación: la pasada tardía empieza de cero en revisión. */
    private IntakeBatch moveTo(IntakeState from, IntakeState to, Optional<Instant> closed,
            Optional<UserId> by) {
        if (state != from) {
            throw new ConflictException("El lote está en " + state + " y no puede pasar a " + to);
        }
        return new IntakeBatch(id, companyId, startedBy, channel, to, createdAt, closed, by, alreadyThere, discarded,
                projectListClosedBy, projectListClosedAt, ClassificationStatus.NONE);
    }
}
