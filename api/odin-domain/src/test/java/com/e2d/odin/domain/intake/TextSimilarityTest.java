package com.e2d.odin.domain.intake;

import static org.assertj.core.api.Assertions.assertThat;

import com.e2d.odin.domain.intake.TextSimilarity.IdPair;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

/** Pruebas unitarias de textlib.py (parte A del estudio), en JUnit. */
class TextSimilarityTest {

    private static String words(String prefix, int n) {
        return IntStream.range(0, n).mapToObj(i -> prefix + i).collect(Collectors.joining(" "));
    }

    private static long[] hashes(String text) {
        return TextSimilarity.shingleHashes(text, 5);
    }

    @Test
    void shingleHashesAreOnePerDistinctShingleSortedAndWithoutRepeats() {
        long[] h = TextSimilarity.shingleHashes("a b a b c", 2);
        assertThat(h).hasSize(3).isSorted().doesNotHaveDuplicates();
        assertThat(TextSimilarity.shingleHashes("a b", 5)).hasSize(1).isEqualTo(TextSimilarity.shingleHashes("a b", 2));
        assertThat(TextSimilarity.shingleHashes("", 5)).hasSize(1);
        assertThat(TextSimilarity.shingleHashes("a b c", 5)).isNotEqualTo(TextSimilarity.shingleHashes("a b d", 5));
    }

    @Test
    void jaccard() {
        assertThat(TextSimilarity.jaccard(Set.of(1, 2), Set.of(2, 3))).isEqualTo(1.0 / 3);
        assertThat(TextSimilarity.jaccard(Set.of(), Set.of())).isEqualTo(1.0);
    }

    @Test
    void jaccardOfSortedHashesCountsTheCommonValues() {
        assertThat(TextSimilarity.jaccard(new long[] {1, 2}, new long[] {2, 3})).isEqualTo(1.0 / 3);
        assertThat(TextSimilarity.jaccard(new long[] {-5, 1, 9}, new long[] {-5, 1, 9})).isEqualTo(1.0);
        assertThat(TextSimilarity.jaccard(new long[] {1}, new long[] {2})).isEqualTo(0.0);
        assertThat(TextSimilarity.jaccard(new long[0], new long[0])).isEqualTo(1.0);
    }

    @Test
    void minHashIsDeterministicAndHas64Functions() {
        long[] s = hashes(words("palabra", 100));
        assertThat(TextSimilarity.minHash(s)).hasSize(64).containsExactly(TextSimilarity.minHash(s));
    }

    @Test
    void minHashEstimatesTheExactJaccard() {
        // 64 funciones: error típico de 0,06; la tolerancia de 0,15 son unas 2,5 desviaciones
        for (int shared : new int[] {0, 25, 50, 75, 90, 100}) {
            long[] a = hashes(words("w", 104));
            long[] b = hashes(words("w", shared + 4).replace("w" + (shared + 3), "z"));
            long[] c = LongStream.range(0, 200).toArray();
            long[] d = LongStream.range(200 - shared * 2L, 400 - shared * 2L).toArray();
            assertThat(estimate(c, d)).as("compartidas %d", shared).isCloseTo(TextSimilarity.jaccard(c, d),
                    org.assertj.core.data.Offset.offset(0.15));
            assertThat(estimate(a, b)).isCloseTo(TextSimilarity.jaccard(a, b), org.assertj.core.data.Offset.offset(0.15));
        }
    }

    private static double estimate(long[] a, long[] b) {
        long[] x = TextSimilarity.minHash(a);
        long[] y = TextSimilarity.minHash(b);
        return IntStream.range(0, x.length).filter(i -> x[i] == y[i]).count() / (double) x.length;
    }

    @Test
    void bandsFindTheAlmostEqualAndNotTheDifferent() {
        long[] a = hashes(words("palabra", 100));
        long[] b = hashes(words("palabra", 98) + " otra cosa");
        long[] c = hashes(words("distinta", 100));
        Map<String, long[]> sigs = Map.of("a", TextSimilarity.minHash(a), "b", TextSimilarity.minHash(b),
                "c", TextSimilarity.minHash(c));
        Set<IdPair> pairs = TextSimilarity.lshCandidates(sigs);
        assertThat(pairs).contains(new IdPair("a", "b")).doesNotContain(new IdPair("a", "c"));
    }
}
