package com.e2d.odin.domain.intake;

import com.e2d.odin.domain.intake.TextSimilarity.IdPair;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * Escaneos y versiones dentro de cada proyecto propuesto (duplicates.py y textlib.py del estudio): tejas de 5 palabras,
 * MinHash y bandas para hallar candidatas, umbral 0,8 de Jaccard, y la señal «sustituye a la póliza nº …». Nunca
 * compara documentos de proyectos distintos. Los documentos sin proyecto (vacío) se comparan entre sí, como en el estudio.
 * La copia exacta (SHA-256 igual) no entra aquí: la resuelve la subida.
 * <p>
 * Por partes, para no tener todos los textos a la vez (encargo 37): {@link #sign} deja de cada documento su firma y sus
 * pólizas, {@link #pairs} da las parejas candidatas de un proyecto, {@link #prepare} lo necesario para juzgar una pareja
 * sin el texto, y {@link #judge} la juzga. {@link #find} hace todo de una vez.
 */
public final class DuplicateFinder {

    /** Un documento del lote: su proyecto propuesto (vacío si es de toda la empresa), si lo leyó el OCR y su texto. */
    public record Candidate(String id, String project, boolean scan, String text) {
    }

    /**
     * SAME_AS_SCAN: {@code documentId} es el escaneo y {@code otherId} el original. SUPERSEDES: {@code documentId}
     * sustituye a {@code otherId}. {@code reason} es un fragmento literal del texto de {@code documentId}.
     */
    public record Duplicate(ProposalKind kind, String documentId, String otherId, String reason) {
    }

    /** Lo que se guarda de cada documento para hallar sus parejas: la firma MinHash y sus pólizas. */
    public record Signature(String id, boolean scan, long[] minHash, Optional<String> ownId, Optional<String> replaced) {
    }

    /** Lo que hace falta para juzgar una pareja, sin el texto: las tejas en long y lo que se puede citar. */
    public record Prepared(String id, boolean scan, long[] shingles, Map<String, String> literals, String type,
            Optional<String> ownId, Optional<String> replaced, Optional<String> replacesFragment, String firstLine) {

        boolean cites(Prepared other) {
            return replaced.isPresent() && replaced.equals(other.ownId);
        }

        Optional<String> latestDate() {
            return literals.keySet().stream().filter(k -> k.startsWith("d")).max(Comparator.naturalOrder());
        }
    }

    private static final int SHINGLE_WORDS = 5;
    private static final double THRESHOLD = 0.8;

    private DuplicateFinder() {
    }

    public static List<Duplicate> find(List<Candidate> candidates) {
        Map<String, List<Candidate>> byProject = new LinkedHashMap<>();
        for (Candidate c : candidates) {
            byProject.computeIfAbsent(c.project() == null ? "" : c.project(), k -> new ArrayList<>()).add(c);
        }
        List<Duplicate> out = new ArrayList<>();
        byProject.values().forEach(docs -> out.addAll(findInProject(docs)));
        out.sort(Comparator.comparing(Duplicate::documentId).thenComparing(Duplicate::otherId));
        return out;
    }

    private static List<Duplicate> findInProject(List<Candidate> docs) {
        Map<String, Prepared> byId = new HashMap<>();
        docs.forEach(c -> byId.put(c.id(), prepare(c)));
        List<Signature> signatures = docs.stream().map(c -> signatureOf(byId.get(c.id()))).toList();
        return pairs(signatures).stream().map(p -> judge(byId.get(p.first()), byId.get(p.second())))
                .flatMap(Optional::stream).toList();
    }

    public static Signature sign(String id, boolean scan, String text) {
        return new Signature(id, scan, TextSimilarity.minHash(shingles(text)), DocumentFacts.ownId(text),
                DocumentFacts.replacedId(text));
    }

    private static Signature signatureOf(Prepared p) {
        return new Signature(p.id(), p.scan(), TextSimilarity.minHash(p.shingles()), p.ownId(), p.replaced());
    }

    public static Prepared prepare(Candidate c) {
        String text = c.text();
        return new Prepared(c.id(), c.scan(), shingles(text), DocumentFacts.literals(text), DocumentFacts.guessType(text),
                DocumentFacts.ownId(text), DocumentFacts.replacedId(text), DocumentFacts.replacesFragment(text),
                text.strip().lines().findFirst().orElse(""));
    }

    private static long[] shingles(String text) {
        return TextSimilarity.shingleHashes(ProjectRules.normalize(text), SHINGLE_WORDS);
    }

    /**
     * Las parejas candidatas de los documentos de un mismo proyecto, en orden: las de las bandas MinHash y las de la
     * propia póliza (la que cita a otra del proyecto, aunque los textos se parezcan poco). Con dos pólizas propias
     * iguales gana la última de la lista.
     */
    public static List<IdPair> pairs(List<Signature> sameProject) {
        Map<String, long[]> signatures = new HashMap<>();
        sameProject.forEach(d -> signatures.put(d.id(), d.minHash()));
        Set<IdPair> pairs = new TreeSet<>(Comparator.comparing(IdPair::first).thenComparing(IdPair::second));
        pairs.addAll(TextSimilarity.lshCandidates(signatures));
        Map<String, Signature> owner = new HashMap<>();
        sameProject.stream().filter(d -> !d.scan() && d.ownId().isPresent()).forEach(d -> owner.put(d.ownId().get(), d));
        for (Signature d : sameProject) {
            d.replaced().map(owner::get).filter(o -> !o.id().equals(d.id()))
                    .ifPresent(o -> pairs.add(TextSimilarity.pair(d.id(), o.id())));
        }
        return List.copyOf(pairs);
    }

    public static Optional<Duplicate> judge(Prepared a, Prepared b) {
        double sim = TextSimilarity.jaccard(a.shingles(), b.shingles());
        boolean sameType = a.type().equals(b.type());
        boolean cites = a.cites(b) || b.cites(a);
        if (sim < THRESHOLD) {
            return sameType && cites ? supersedes(a, b) : Optional.empty();
        }
        boolean sameFacts = TextSimilarity.jaccard(a.literals().keySet(), b.literals().keySet()) >= THRESHOLD;
        if ((a.scan() || b.scan()) && sameFacts) {
            return Optional.of(sameAsScan(a, b));
        }
        return sameType && !sameFacts && !(a.scan() && b.scan()) ? supersedes(a, b) : Optional.empty();
    }

    private static Duplicate sameAsScan(Prepared a, Prepared b) {
        boolean aIsScan = a.scan() && (!b.scan() || a.id().compareTo(b.id()) > 0);
        Prepared scan = aIsScan ? a : b;
        Prepared original = aIsScan ? b : a;
        String reason = scan.literals().entrySet().stream().filter(e -> original.literals().containsKey(e.getKey()))
                .map(Map.Entry::getValue).findFirst().orElse(scan.firstLine());
        return new Duplicate(ProposalKind.SAME_AS_SCAN, scan.id(), original.id(), reason);
    }

    /** El que cita al otro lo sustituye; si no, el de fecha más reciente. Sin orden claro, no se propone nada. */
    private static Optional<Duplicate> supersedes(Prepared a, Prepared b) {
        if (a.cites(b) || b.cites(a)) {
            Prepared newer = a.cites(b) ? a : b;
            Prepared older = newer == a ? b : a;
            return Optional.of(new Duplicate(ProposalKind.SUPERSEDES, newer.id(), older.id(),
                    newer.replacesFragment().orElseThrow()));
        }
        int order = a.latestDate().orElse("").compareTo(b.latestDate().orElse(""));
        if (order == 0) {
            return Optional.empty();
        }
        Prepared newer = order > 0 ? a : b;
        Prepared older = newer == a ? b : a;
        return Optional.of(new Duplicate(ProposalKind.SUPERSEDES, newer.id(), older.id(),
                newer.literals().get(newer.latestDate().orElseThrow())));
    }
}
