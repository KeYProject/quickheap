package edu.kit.quickheap;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exact branch tests for the private helpers (reached by reflection):
 * the binary search in {@code classify}, the LCG index draw, and every
 * move/keep arm of {@code partition}.
 */
class QuickHeapInternalsTest {

    // ---- classify: binary-search outcomes ------------------------------------------------

    @Test
    void classifyAllPivotsGreaterThanXReturnsBottom() {
        QuickHeap h = pivots(40, 30, 20, 10);
        assertEquals(4, QuickHeapTestSupport.classify(h, 5));
        assertEquals(4, QuickHeapTestSupport.classify(h, 9));
        assertEquals(4, QuickHeapTestSupport.classify(h, Integer.MIN_VALUE));
    }

    @Test
    void classifyFirstPivotLessOrEqualReturnsZero() {
        QuickHeap h = pivots(40, 30, 20, 10);
        assertEquals(0, QuickHeapTestSupport.classify(h, 40));
        assertEquals(0, QuickHeapTestSupport.classify(h, 41));
        assertEquals(0, QuickHeapTestSupport.classify(h, Integer.MAX_VALUE));
    }

    @Test
    void classifyMiddlePivotsReturnsFirstLessOrEqual() {
        QuickHeap h = pivots(40, 30, 20, 10);
        assertEquals(1, QuickHeapTestSupport.classify(h, 39));
        assertEquals(1, QuickHeapTestSupport.classify(h, 30));
        assertEquals(2, QuickHeapTestSupport.classify(h, 29));
        assertEquals(2, QuickHeapTestSupport.classify(h, 20));
        assertEquals(3, QuickHeapTestSupport.classify(h, 19));
    }

    @Test
    void classifyLastPivotOutcomes() {
        QuickHeap h = pivots(40, 30, 20, 10);
        assertEquals(3, QuickHeapTestSupport.classify(h, 10));
        assertEquals(3, QuickHeapTestSupport.classify(h, 11));
    }

    @Test
    void classifyEmptyPivotArrayReturnsZero() {
        QuickHeap h = new QuickHeap(0L);
        assertEquals(0, h.np);
        assertEquals(0, QuickHeapTestSupport.classify(h, 123));
        assertEquals(0, QuickHeapTestSupport.classify(h, Integer.MIN_VALUE));
    }

    @Test
    void classifySinglePivot() {
        QuickHeap h = pivots(5);
        assertEquals(1, QuickHeapTestSupport.classify(h, 4));
        assertEquals(0, QuickHeapTestSupport.classify(h, 5));
        assertEquals(0, QuickHeapTestSupport.classify(h, 6));
    }

    private static QuickHeap pivots(int... pivots) {
        QuickHeap h = new QuickHeap(0L);
        h.pivots = Arrays.copyOf(pivots, Math.max(128, pivots.length));
        h.np = pivots.length;
        return h;
    }

    // ---- randomIndex: range and determinism ----------------------------------------------

    @Test
    void randomIndexStaysInRangeAcrossManyStatesAndLengths() {
        int[] lengths = { 1, 2, 3, 7, 16, 128, 1_000 };
        long[] seeds = { 0L, 1L, -1L, Long.MIN_VALUE, Long.MAX_VALUE,
                QuickHeap.DEFAULT_SEED, 42L, 0xDEADBEEFL };
        for (int len : lengths) {
            for (long seed : seeds) {
                QuickHeap h = new QuickHeap(seed);
                for (int draw = 0; draw < 50; draw++) {
                    int index = QuickHeapTestSupport.randomIndex(h, len);
                    assertTrue(index >= 0 && index < len,
                            "index " + index + " out of [0," + len + ")");
                }
            }
        }
    }

    @Test
    void randomIndexIsDeterministicForEqualSeeds() {
        int[] lengths = { 1, 2, 3, 16, 999 };
        long[] seeds = { 0L, 7L, 123456789L, Long.MIN_VALUE };
        for (int len : lengths) {
            for (long seed : seeds) {
                QuickHeap a = new QuickHeap(seed);
                QuickHeap b = new QuickHeap(seed);
                for (int draw = 0; draw < 20; draw++) {
                    int ra = QuickHeapTestSupport.randomIndex(a, len);
                    int rb = QuickHeapTestSupport.randomIndex(b, len);
                    assertEquals(rb, ra);
                    assertEquals(b.state, a.state);
                }
            }
        }
    }

    @Test
    void randomIndexLengthOneAlwaysReturnsZeroAndAdvancesState() {
        QuickHeap h = new QuickHeap(99L);
        assertEquals(0, QuickHeapTestSupport.randomIndex(h, 1));
        long afterFirst = h.state;
        assertEquals(0, QuickHeapTestSupport.randomIndex(h, 1));
        assertTrue(afterFirst != h.state);
    }

    // ---- partition: pivot position and move/keep tie rules -------------------------------

    @Test
    void partitionWithPivotFirstKeepsPivotAndLargerValues() {
        int[] b = { 5, 1, 10, 5, 5 };
        int[] moved = new int[b.length];
        int kept = QuickHeapTestSupport.partition(new QuickHeap(0L), b, b.length, 0, moved);

        assertEquals(2, kept);
        assertArrayEquals(new int[] { 5, 10 }, Arrays.copyOf(b, kept));
        assertArrayEquals(new int[] { 1, 5, 5 }, Arrays.copyOf(moved, b.length - kept));
    }

    @Test
    void partitionWithPivotMiddleSeparatesSmallAndLarge() {
        int[] b = { 1, 9, 5, 3, 7 };
        int[] moved = new int[b.length];
        int kept = QuickHeapTestSupport.partition(new QuickHeap(0L), b, b.length, 2, moved);

        assertEquals(3, kept);
        assertArrayEquals(new int[] { 9, 5, 7 }, Arrays.copyOf(b, kept));
        assertArrayEquals(new int[] { 1, 3 }, Arrays.copyOf(moved, b.length - kept));
    }

    @Test
    void partitionWithPivotLastMovesNothing() {
        int[] b = { 10, 20, 5 };
        int[] moved = new int[b.length];
        int kept = QuickHeapTestSupport.partition(new QuickHeap(0L), b, b.length, 2, moved);

        assertEquals(3, kept);
        assertArrayEquals(new int[] { 10, 20, 5 }, Arrays.copyOf(b, kept));
    }

    @Test
    void partitionAllEqualKeepsPivotAndPrePivotCopies() {
        int[] b = { 7, 7, 7, 7 };
        int[] moved = new int[b.length];
        int kept = QuickHeapTestSupport.partition(new QuickHeap(0L), b, b.length, 1, moved);

        assertEquals(2, kept);
        assertArrayEquals(new int[] { 7, 7 }, Arrays.copyOf(b, kept));
        assertArrayEquals(new int[] { 7, 7 }, Arrays.copyOf(moved, b.length - kept));
    }

    /**
     * Exercises the tie rule {@code j > pidx && b[j] <= p} together with the pure
     * {@code b[j] < p} arm and the greater-than-pivot keep arm.
     */
    @Test
    void partitionTieRuleKeepsEqualsBeforePivotAndMovesEqualsAfterIt() {
        int[] b = { 5, 4, 5, 6, 5, 3 };
        int[] moved = new int[b.length];
        int kept = QuickHeapTestSupport.partition(new QuickHeap(0L), b, b.length, 2, moved);

        assertEquals(3, kept);
        assertArrayEquals(new int[] { 5, 5, 6 }, Arrays.copyOf(b, kept));
        assertArrayEquals(new int[] { 4, 5, 3 }, Arrays.copyOf(moved, b.length - kept));
    }

    @Test
    void partitionPivotFirstWithAllOthersGreaterMovesNothing() {
        int[] b = { 5, 10, 20 };
        int[] moved = new int[b.length];
        int kept = QuickHeapTestSupport.partition(new QuickHeap(0L), b, b.length, 0, moved);

        assertEquals(3, kept);
        assertArrayEquals(new int[] { 5, 10, 20 }, Arrays.copyOf(b, kept));
    }

    @Test
    void partitionMinimalLengthTwo() {
        int[] b = { 2, 1 };
        int[] moved = new int[b.length];
        int kept = QuickHeapTestSupport.partition(new QuickHeap(0L), b, b.length, 0, moved);

        assertEquals(1, kept);
        assertArrayEquals(new int[] { 2 }, Arrays.copyOf(b, kept));
        assertArrayEquals(new int[] { 1 }, Arrays.copyOf(moved, b.length - kept));
    }
}
