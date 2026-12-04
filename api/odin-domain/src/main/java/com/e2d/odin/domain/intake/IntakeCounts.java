package com.e2d.odin.domain.intake;

/**
 * Lo que se sabe del lote por sus documentos: subidos, en lectura (incluidos los escaneos sin texto), aún pendientes de
 * confirmar, los escaneos sin texto (esperan al lector OCR o los está leyendo), y los ya leídos y los que no se pudieron
 * leer.
 */
public record IntakeCounts(int uploaded, int reading, int pending, int awaitingReader, int read, int failed) {

    /**
     * Los escaneos sin texto no cuentan como leyéndose: sin lector OCR esperan sin plazo, y con la lista terminada se
     * clasifican cuando se lean. No detienen el lote. Se aplica una sola vez.
     */
    public IntakeCounts withoutReader() {
        return new IntakeCounts(uploaded, reading - awaitingReader, pending, awaitingReader, read, failed);
    }
}
