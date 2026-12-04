package com.e2d.odin.domain.intake;

import java.time.Instant;
import java.util.Optional;

/**
 * La clasificación de un lote en lectura: cuándo empezó la pasada en curso y, si falló, cómo. Una marca de inicio que
 * sigue ahí en la pasada siguiente es una clasificación cortada.
 */
public record ClassificationStatus(Optional<Instant> startedAt, Optional<ClassificationFailure> failure) {

    public static final ClassificationStatus NONE = new ClassificationStatus(Optional.empty(), Optional.empty());
}
