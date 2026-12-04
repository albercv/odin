package com.e2d.odin.application.port;

import com.e2d.odin.domain.intake.DuplicateFinder;
import com.e2d.odin.domain.shared.DocumentId;
import java.util.Optional;

/**
 * Lo que la clasificación deja de un documento del lote, nunca su texto (encargo 39): su grupo de duplicados (el
 * proyecto propuesto único, "" sin ninguno, vacío si es ambiguo), su número si es ficha de caso, si es escaneo y su firma.
 * Es la marca de «ya clasificado». {@code pending} solo vale al leer.
 */
public record ClassifiedDocument(DocumentId id, Optional<String> group, Optional<String> caseNumber, boolean scan,
        Optional<DuplicateFinder.Signature> signature, boolean pending) {
}
