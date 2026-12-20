package edu.kit.quickheap;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Growth paths: {@code appendToBucket}'s full/not-full split,
 * {@code growBucketArray} for the first/middle/last bucket (including empty
 * siblings), and the two bookkeeping doublings, both directly and from inside
 * {@code drainBottom}'s partition loop.
 */
class QuickHeapGrowthTest {

    @Test
    void growBucketArrayFirstBucketRebuildsArena() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 100, 50 },
                new int[] { 110, 120 },
                new int[] { 75 },
                new int[] { 25, 30 });

        h.push(150);

        assertEquals(3, h.lens[0]);
        assertEquals(1, h.lens[1]);
        assertEquals(2, h.lens[2]);
        assertEquals(6, h.size_);
        assertArrayEquals(new int[] { 0, 4, 5 }, Arrays.copyOf(h.bucketStart, 3));
        assertArrayEquals(new int[] { 4, 1, 2 }, Arrays.copyOf(h.bucketCap, 3));
        assertArrayEquals(new int[] { 110, 120, 150, 0, 75, 25, 30 },
                Arrays.copyOf(h.bucketData, 7));
        assertTrue(h.isHealthy());
    }

    @Test
    void growBucketArrayMiddleBucketRebuildsArena() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 100, 50 },
                new int[] { 110, 120 },
                new int[] { 75, 80 },
                new int[] { 25, 30 });

        h.push(90);

        assertEquals(2, h.lens[0]);
        assertEquals(3, h.lens[1]);
        assertEquals(2, h.lens[2]);
        assertEquals(7, h.size_);
        assertArrayEquals(new int[] { 0, 2, 6 }, Arrays.copyOf(h.bucketStart, 3));
        assertArrayEquals(new int[] { 2, 4, 2 }, Arrays.copyOf(h.bucketCap, 3));
        assertArrayEquals(new int[] { 110, 120, 75, 80, 90, 0, 25, 30 },
                Arrays.copyOf(h.bucketData, 8));
        assertTrue(h.isHealthy());
    }

    @Test
    void growBucketArrayLastBucketRebuildsArena() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 100, 50 },
                new int[] { 110, 120 },
                new int[] { 75 },
                new int[] { 25, 30 });

        h.push(10);

        assertEquals(2, h.lens[0]);
        assertEquals(1, h.lens[1]);
        assertEquals(3, h.lens[2]);
        assertEquals(6, h.size_);
        assertArrayEquals(new int[] { 0, 2, 3 }, Arrays.copyOf(h.bucketStart, 3));
        assertArrayEquals(new int[] { 2, 1, 4 }, Arrays.copyOf(h.bucketCap, 3));
        assertArrayEquals(new int[] { 110, 120, 75, 25, 30, 10, 0 },
                Arrays.copyOf(h.bucketData, 7));
        assertTrue(h.isHealthy());
    }

    /**
     * The grown bucket is copied element by element while an empty sibling bucket is
     * skipped by the inner copy loop (zero live elements).
     */
    @Test
    void growBucketArrayHandlesEmptySiblingBucket() {
        QuickHeap h = QuickHeapTestSupport.heap(
                new int[] { 50 },
                new int[] { 60, 70, 80 },
                new int[] { });

        h.push(100);

        assertEquals(4, h.lens[0]);
        assertEquals(0, h.lens[1]);
        assertEquals(4, h.size_);
        assertArrayEquals(new int[] { 0, 6 }, Arrays.copyOf(h.bucketStart, 2));
        assertArrayEquals(new int[] { 6, 0 }, Arrays.copyOf(h.bucketCap, 2));
        assertArrayEquals(new int[] { 60, 70, 80, 100, 0, 0 },
                Arrays.copyOf(h.bucketData, 6));
    }

    @Test
    void appendToBucketNotFullDoesNotAllocate() {
        QuickHeap h = new QuickHeap(0L);
        int[] start = h.bucketStart;
        int[] cap = h.bucketCap;
        int[] data = h.bucketData;

        h.push(-11);

        assertEquals(1, h.lens[0]);
        assertEquals(-11, h.bucketData[h.bucketStart[0]]);
        assertEquals(1, h.size_);
        assertArrayEquals(start, h.bucketStart);
        assertArrayEquals(cap, h.bucketCap);
        assertArrayEquals(data, h.bucketData);
        assertTrue(h.isHealthy());
    }

    /**
     * {@code drainBottom} creates a new bucket. Here {@code nb == bucketStart.length}
     * before that creation, so the bookkeeping arrays must double inside the loop.
     */
    @Test
    void bucketBookkeepingGrowsInsideDrain() {
        long seed = 20_240_601L;
        int len = 4;
        int pidx = QuickHeapTestSupport.probeRandomIndex(seed, len);
        int[] values = { 20, 20, 20, 20 };
        values[pidx] = 30;
        QuickHeap h = QuickHeapTestSupport.bottomHeap(seed,
                new int[] { 700, 600, 500, 400, 300, 200, 100 }, values);

        assertEquals(8, h.nb);
        assertEquals(8, h.bucketStart.length);

        assertEquals(20, h.pop());

        assertEquals(16, h.bucketStart.length);
        assertEquals(16, h.bucketCap.length);
        assertEquals(16, h.lens.length);
        assertEquals(10, h.size_);
        assertTrue(h.isHealthy());
    }

    /**
     * {@code drainBottom} appends a pivot while {@code np == pivots.length}; the pivot
     * array must double and keep the old pivots. The bucket arrays stay at their old
     * length, so this exercises the pivot-doubling branch independently.
     */
    @Test
    void pivotBookkeepingGrowsInsideDrain() {
        long seed = 0x9999L;
        int len = 3;
        int pidx = QuickHeapTestSupport.probeRandomIndex(seed, len);
        int[] values = { 20, 20, 20 };
        values[pidx] = 30;
        QuickHeap h = QuickHeapTestSupport.bottomHeap(seed, new int[] { 200, 100 }, values);
        h.pivots = Arrays.copyOf(h.pivots, 2);

        assertEquals(2, h.pivots.length);
        assertEquals(8, h.bucketStart.length);

        assertEquals(20, h.pop());

        assertEquals(5, h.pivots.length);
        assertEquals(200, h.pivots[0]);
        assertEquals(100, h.pivots[1]);
        assertEquals(8, h.bucketStart.length);
        assertEquals(4, h.size_);
        assertTrue(h.isHealthy());
    }

    @Test
    void bucketCapacityDoublingPreservesEveryOldSlot() {
        QuickHeap h = new QuickHeap(0L);
        h.bucketStart = new int[] { 0, 5, 9 };
        h.bucketCap = new int[] { 5, 1, 8 };
        h.lens = new int[] { 5, 0, 7 };
        h.nb = 2;

        QuickHeapTestSupport.growBucketCapacity(h);

        assertArrayEquals(new int[] { 0, 5, 9, 0, 0, 0 }, h.bucketStart);
        assertArrayEquals(new int[] { 5, 1, 8, 0, 0, 0 }, h.bucketCap);
        assertArrayEquals(new int[] { 5, 0, 7, 0, 0, 0 }, h.lens);
    }

    @Test
    void pivotCapacityDoublingPreservesEveryOldSlot() {
        QuickHeap h = new QuickHeap(0L);
        h.pivots = new int[] { 90, 80, 70 };
        h.np = 2;

        QuickHeapTestSupport.growPivotCapacity(h);

        assertArrayEquals(new int[] { 90, 80, 70, 0, 0, 0, 0 }, h.pivots);
    }
}
