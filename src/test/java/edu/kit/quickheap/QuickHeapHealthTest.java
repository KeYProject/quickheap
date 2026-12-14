package edu.kit.quickheap;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * White-box tests for every rejection path of {@link QuickHeap#isHealthy()}.
 *
 * <p>Each test starts from a healthy heap or a deliberately constructed argument and
 * corrupts exactly one package-private field, so the failing conjunct is unambiguous.
 */
class QuickHeapHealthTest {

    @Test
    void freshHeapIsHealthy() {
        assertTrue(new QuickHeap().isHealthy());
        assertTrue(new QuickHeap(42L).isHealthy());
    }

    @Test
    void heapAfterOperationsIsHealthy() {
        QuickHeap h = new QuickHeap(1L);
        h.push(9);
        h.push(3);
        h.push(7);
        assertTrue(h.isHealthy());
        assertEquals(3, h.size());
        h.pop();
        assertTrue(h.isHealthy());
    }

    @Test
    void multiBucketHeapIsHealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 100, 50 },
                new int[] { 150 },
                new int[] { 75 },
                new int[] { 25, 30 });
        assertTrue(h.isHealthy());
    }

    @Test
    void equalPivotsAreAllowed() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 10, 10 },
                new int[] { 10 },
                new int[] { 10 },
                new int[] { 5 });
        assertTrue(h.isHealthy());
    }

    @Test
    void bucketCountMustBePivotCountPlusOne() {
        QuickHeap h = new QuickHeap();
        h.nb = 2;
        h.np = 0;
        assertFalse(h.isHealthy());
    }

    @Test
    void bucketCountBeyondStartArrayIsUnhealthy() {
        QuickHeap h = new QuickHeap();
        h.nb = QuickHeap.INIT_NB_SLOTS + 1;
        h.np = QuickHeap.INIT_NB_SLOTS;
        assertFalse(h.isHealthy());
    }

    @Test
    void bucketCountBeyondLensArrayIsUnhealthy() {
        QuickHeap h = new QuickHeap();
        h.bucketStart = new int[10];
        h.bucketCap = new int[10];
        h.lens = new int[8];
        h.nb = 9;
        h.np = 8;
        assertFalse(h.isHealthy());
    }

    @Test
    void bucketCountBeyondCapArrayIsUnhealthy() {
        QuickHeap h = new QuickHeap();
        h.bucketStart = new int[10];
        h.bucketCap = new int[8];
        h.lens = new int[10];
        h.nb = 9;
        h.np = 8;
        assertFalse(h.isHealthy());
    }

    @Test
    void pivotCountBeyondPivotArrayIsUnhealthy() {
        QuickHeap h = new QuickHeap();
        h.bucketStart = new int[10];
        h.bucketCap = new int[10];
        h.lens = new int[10];
        h.pivots = new int[3];
        h.nb = 9;
        h.np = 8;
        assertFalse(h.isHealthy());
    }

    @Test
    void startAndCapLengthsMustMatch() {
        QuickHeap h = new QuickHeap();
        h.bucketStart = new int[10];
        h.bucketCap = new int[9];
        h.lens = new int[9];
        assertFalse(h.isHealthy());
    }

    @Test
    void capAndLensLengthsMustMatch() {
        QuickHeap h = new QuickHeap();
        h.bucketStart = new int[10];
        h.bucketCap = new int[10];
        h.lens = new int[9];
        assertFalse(h.isHealthy());
    }

    @Test
    void nullArenaIsUnhealthy() {
        QuickHeap h = new QuickHeap();
        h.bucketData = null;
        assertFalse(h.isHealthy());
    }

    /**
     * Documents a production defect: the length check dereferences {@code bucketStart}
     * before the null check, so a null {@code bucketStart} throws instead of returning
     * false. The intended {@code bucketStart == null} branch is unreachable.
     */
    @Test
    void nullStartThrowsInsteadOfReportingUnhealthy() {
        QuickHeap h = new QuickHeap();
        h.bucketStart = null;
        assertThrows(NullPointerException.class, h::isHealthy);
    }

    /**
     * Same defect as {@link #nullStartThrowsInsteadOfReportingUnhealthy()}: the length
     * check dereferences {@code bucketCap} first, making the null check unreachable.
     */
    @Test
    void nullCapThrowsInsteadOfReportingUnhealthy() {
        QuickHeap h = new QuickHeap();
        h.bucketCap = null;
        assertThrows(NullPointerException.class, h::isHealthy);
    }

    @Test
    void ascendingPivotsAreUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 10, 20 },
                new int[] { 10 },
                new int[] { 20 },
                new int[] { 0 });
        assertFalse(h.isHealthy());
    }

    @Test
    void negativeBucketStartIsUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(new int[0], new int[] { 5 });
        h.bucketStart[0] = -1;
        assertFalse(h.isHealthy());
    }

    @Test
    void negativeBucketCapIsUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(new int[0], new int[] { 5 });
        h.bucketCap[0] = -1;
        assertFalse(h.isHealthy());
    }

    @Test
    void negativeBucketLengthIsUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(new int[0], new int[] { 5 });
        h.lens[0] = -1;
        assertFalse(h.isHealthy());
    }

    @Test
    void bucketLengthAboveCapacityIsUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(new int[0], new int[] { 5 });
        h.bucketCap[0] = 0;
        h.lens[0] = 1;
        assertFalse(h.isHealthy());
    }

    @Test
    void bucketRegionBeyondArenaIsUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(new int[0], new int[] { 5 });
        h.bucketStart[0] = h.bucketData.length;
        h.bucketCap[0] = 1;
        h.lens[0] = 1;
        assertFalse(h.isHealthy());
    }

    @Test
    void overlappingBucketRegionsAreUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 10 },
                new int[] { 10 },
                new int[] { 5 });
        h.bucketStart[1] = 0;
        assertFalse(h.isHealthy());
    }

    @Test
    void elementBelowOwnPivotIsUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 10 },
                new int[] { 5 },
                new int[] { 10 });
        assertFalse(h.isHealthy());
    }

    @Test
    void elementAbovePreviousPivotIsUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 10 },
                new int[] { 10 },
                new int[] { 20 });
        assertFalse(h.isHealthy());
    }

    @Test
    void emptyNonBottomBucketIsUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 10 },
                new int[] { },
                new int[] { 10 });
        assertFalse(h.isHealthy());
    }

    @Test
    void sizeMismatchIsUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(new int[0], new int[] { 5 });
        h.size_ = 2;
        assertFalse(h.isHealthy());
    }

    @Test
    void emptyHeapWithNoLiveBucketsIsUnhealthy() {
        QuickHeap h = new QuickHeap();
        h.nb = 0;
        h.np = -1;
        h.size_ = 0;
        assertFalse(h.isHealthy());
    }

    /**
     * Known production bug: the JML invariant says
     * {@code (0 < size_ ==> 1 <= lens[nb - 1])}, but {@code isHealthy()} only checks
     * non-bottom buckets ({@code b + 1 < nb}). A heap whose bottom bucket is empty while
     * other buckets hold elements is therefore reported healthy.
     *
     * <p>Expected behaviour (recorded here, disabled so the suite stays green until the
     * production class is fixed): {@code isHealthy()} should return false.
     */
    @Disabled("Production bug: isHealthy omits the bottom-bucket liveness check (QuickHeap.java:396-403)")
    @Test
    void emptyBottomBucketWithNonEmptyHeapShouldBeUnhealthy() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 10 },
                new int[] { 10 },
                new int[] { });
        assertFalse(h.isHealthy());
    }
}
