package edu.kit.quickheap;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Branch-level tests for the public operations: constructors, size/isEmpty, push/pop,
 * and the drain loop's early/natural exit paths. White-box states are built through
 * {@link QuickHeapTestSupport} so that every path is reached deterministically instead
 * of relying on a long randomized workload.
 */
class QuickHeapBranchCoverageTest {

    @Test
    void defaultConstructorCreatesEmptyHeapWithDefaultSeed() {
        QuickHeap h = new QuickHeap();
        assertEquals(0, h.size());
        assertTrue(h.isEmpty());
        assertEquals(0, h.size_);
        assertEquals(1, h.nb);
        assertEquals(0, h.np);
        assertEquals(QuickHeap.DEFAULT_SEED, h.state);
        assertEquals(0, h.bucketStart[0]);
        assertEquals(QuickHeap.INIT_ARENA_SIZE, h.bucketCap[0]);
        assertEquals(h.bucketData.length, h.bucketCap[0]);
        assertEquals(0, h.lens[0]);
        assertTrue(h.isHealthy());
    }

    @Test
    void seededConstructorStoresSeedAndCreatesEmptyHeap() {
        QuickHeap h = new QuickHeap(123456789L);
        assertEquals(123456789L, h.state);
        assertEquals(0, h.size());
        assertTrue(h.isEmpty());
        assertEquals(1, h.nb);
        assertEquals(0, h.np);
        assertEquals(0, h.lens[0]);
        assertTrue(h.isHealthy());
    }

    @Test
    void sizeAndEmptinessTrackPushAndPop() {
        QuickHeap h = new QuickHeap(1L);
        assertTrue(h.isEmpty());
        assertEquals(0, h.size());
        h.push(4);
        assertFalse(h.isEmpty());
        assertEquals(1, h.size());
        h.push(9);
        assertEquals(2, h.size());
        assertEquals(4, h.pop());
        assertEquals(1, h.size());
        assertFalse(h.isEmpty());
        assertEquals(9, h.pop());
        assertEquals(0, h.size());
        assertTrue(h.isEmpty());
    }

    @Test
    void popOnEmptyThrowsIllegalArgument() {
        QuickHeap h = new QuickHeap();
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, h::pop);
        assertEquals("empty", ex.getMessage());
    }

    @Test
    void pushToNonFullBucketAppendsWithoutGrowing() {
        QuickHeap h = new QuickHeap(0L);
        int arenaLength = h.bucketData.length;
        h.push(7);
        assertEquals(1, h.lens[0]);
        assertEquals(0, h.bucketStart[0]);
        assertEquals(7, h.bucketData[0]);
        assertEquals(1, h.size_);
        assertEquals(arenaLength, h.bucketData.length);
        assertTrue(h.isHealthy());
    }

    @Test
    void pushThatFillsBottomBucketThenGrowsIt() {
        QuickHeap h = new QuickHeap(0L);
        for (int i = 0; i < QuickHeap.INIT_ARENA_SIZE; i++) {
            h.push(i);
        }
        assertEquals(QuickHeap.INIT_ARENA_SIZE, h.lens[0]);
        assertEquals(QuickHeap.INIT_ARENA_SIZE, h.bucketCap[0]);

        h.push(QuickHeap.INIT_ARENA_SIZE);

        assertEquals(QuickHeap.INIT_ARENA_SIZE + 1, h.lens[0]);
        assertEquals(2 * QuickHeap.INIT_ARENA_SIZE, h.bucketCap[0]);
        assertEquals(2 * QuickHeap.INIT_ARENA_SIZE, h.bucketData.length);
        assertEquals(QuickHeap.INIT_ARENA_SIZE + 1, h.size_);
        assertTrue(h.isHealthy());
        for (int i = 0; i <= QuickHeap.INIT_ARENA_SIZE; i++) {
            assertEquals(i, h.pop());
        }
    }

    @Test
    void popSingleElementUsesNoPivotBranch() {
        QuickHeap h = new QuickHeap(0L);
        h.push(42);
        assertEquals(1, h.nb);
        assertEquals(0, h.np);
        assertEquals(42, h.pop());
        assertEquals(0, h.lens[0]);
        assertEquals(0, h.size_);
        assertEquals(1, h.nb);
        assertEquals(0, h.np);
        assertTrue(h.isHealthy());
    }

    /**
     * Bottom bucket of two distinct values: the chosen pivot is the larger one, so the
     * partition moves exactly one element, the loop exits after one pass, and the
     * post-loop {@code np > 0} branch removes the temporary pivot/bucket.
     */
    @Test
    void popNaturalExitRemovesTemporaryPivotAndBucket() {
        long seed = 0x51EEDL;
        int len = 2;
        int pidx = QuickHeapTestSupport.probeRandomIndex(seed, len);
        int[] values = { 20, 20 };
        values[pidx] = 30;
        QuickHeap h = QuickHeapTestSupport.bottomHeap(seed, new int[0], values);

        assertEquals(20, h.pop());

        assertEquals(1, h.nb);
        assertEquals(0, h.np);
        assertEquals(1, h.lens[0]);
        assertEquals(30, h.bucketData[h.bucketStart[0]]);
        assertEquals(1, h.size_);
        assertTrue(h.isHealthy());
        assertEquals(30, h.pop());
        assertTrue(h.isEmpty());
    }

    /**
     * Partition moves nothing exactly when the pivot is already a minimum: all other
     * values are strictly larger. {@code drainBottom} must return the pivot directly,
     * shift the tail down, and not create a pivot/bucket.
     */
    @Test
    void popEarlyExitWhenPartitionMovesNothing() {
        long seed = 0xBEEFL;
        int len = 4;
        int pidx = QuickHeapTestSupport.probeRandomIndex(seed, len);
        int[] values = { 20, 20, 20, 20 };
        values[pidx] = 5;
        QuickHeap h = QuickHeapTestSupport.bottomHeap(seed, new int[0], values);

        assertEquals(5, h.pop());

        assertEquals(1, h.nb);
        assertEquals(0, h.np);
        assertEquals(len - 1, h.lens[0]);
        assertEquals(len - 1, h.size_);
        assertTrue(h.isHealthy());
        for (int i = 0; i < len - 1; i++) {
            assertEquals(20, h.pop());
        }
        assertTrue(h.isEmpty());
    }

    @Test
    void popEarlyExitWithLivePivotKeepsBucketCount() {
        long seed = 0xCAFEL;
        int len = 3;
        int pidx = QuickHeapTestSupport.probeRandomIndex(seed, len);
        int[] values = { 20, 20, 20 };
        values[pidx] = 5;
        QuickHeap h = QuickHeapTestSupport.bottomHeap(seed, new int[] { 100 }, values);

        assertEquals(2, h.nb);
        assertEquals(1, h.np);
        assertEquals(5, h.pop());

        assertEquals(2, h.nb);
        assertEquals(1, h.np);
        assertEquals(len - 1, h.lens[1]);
        assertEquals(3, h.size_);
        assertTrue(h.isHealthy());
    }

    @Test
    void duplicatesDrainCompletelyAndStayHealthy() {
        QuickHeap h = new QuickHeap(17L);
        int n = 2_000;
        for (int i = 0; i < n; i++) {
            h.push(7);
        }
        for (int i = 0; i < n; i++) {
            assertEquals(7, h.pop());
            assertTrue(h.isHealthy());
        }
        assertTrue(h.isEmpty());
        assertTrue(h.isHealthy());
    }

    @Test
    void extremeValuesDrainInSortedOrder() {
        int[] values = { Integer.MAX_VALUE, Integer.MIN_VALUE, 0, -1, 1, Integer.MAX_VALUE, Integer.MIN_VALUE };
        int[] sorted = values.clone();
        Arrays.sort(sorted);
        QuickHeap h = new QuickHeap(3L);
        for (int v : values) {
            h.push(v);
        }
        for (int v : sorted) {
            assertEquals(v, h.pop());
        }
        assertTrue(h.isEmpty());
    }
}
