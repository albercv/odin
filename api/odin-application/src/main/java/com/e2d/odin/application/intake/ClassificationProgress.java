package com.e2d.odin.application.intake;

import com.e2d.odin.domain.intake.IntakeBatchId;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Por dónde va la clasificación de cada lote, solo en memoria: la escribe la clasificación y la lee la vista del lote.
 * Tras un reinicio no hay progreso; la marca de inicio del lote dice que se cortó.
 */
public class ClassificationProgress {

    public enum Stage { PROPOSALS, CASE_LINKS, DUPLICATES }

    /** done de total: documentos en PROPOSALS y CASE_LINKS, grupos de proyecto en DUPLICATES. */
    public record Step(Stage stage, int done, int total, Instant updatedAt) {
    }

    private final Map<IntakeBatchId, Step> steps = new ConcurrentHashMap<>();

    public void advance(IntakeBatchId batch, Stage stage, int done, int total, Instant now) {
        steps.put(batch, new Step(stage, done, total, now));
    }

    public void finish(IntakeBatchId batch) {
        steps.remove(batch);
    }

    public Optional<Step> current(IntakeBatchId batch) {
        return Optional.ofNullable(steps.get(batch));
    }
}
