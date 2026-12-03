package com.e2d.odin.domain.intake;

/** Por qué se paró la clasificación de un lote: sin memoria, cortada (la API se paró a mitad) o cualquier otro fallo. */
public enum ClassificationFailureKind {
    OUT_OF_MEMORY,
    INTERRUPTED,
    ERROR
}
