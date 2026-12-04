package com.e2d.odin.domain.intake;

/**
 * Lo que se sabe del lote por sus documentos: subidos, en lectura (incluidos los que esperan al lector OCR), aún
 * pendientes de confirmar, de ellos los que esperan al lector OCR, y los ya leídos y los que no se pudieron leer.
 */
public record IntakeCounts(int uploaded, int reading, int pending, int awaitingReader, int read, int failed) {

    /** Sin lector OCR, lo que espera al lector no se está leyendo: espera sin plazo y no detiene el lote. */
    public IntakeCounts withoutReader() {
        return new IntakeCounts(uploaded, reading - awaitingReader, pending, awaitingReader, read, failed);
    }
}
