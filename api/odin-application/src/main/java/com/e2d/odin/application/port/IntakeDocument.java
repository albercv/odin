package com.e2d.odin.application.port;

import com.e2d.odin.domain.shared.DocumentId;
import java.util.Optional;

/**
 * Un documento leído y pendiente de un lote, con lo que la clasificación necesita: su orden de llegada (para leer por
 * tandas), su carpeta, su texto y si lo leyó el OCR.
 */
public record IntakeDocument(DocumentId id, long seq, Optional<String> path, String text, boolean scan) {
}
