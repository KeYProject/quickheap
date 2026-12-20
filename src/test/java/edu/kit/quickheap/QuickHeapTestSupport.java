package edu.kit.quickheap;

import java.lang.reflect.Method;

/**
 * Shared helpers for the white-box coverage tests.
 *
 * <p>The production class deliberately keeps its state and helpers package-private/private
 * so the KeY proofs stay in one class. Tests in this package may read and write the
 * package-private fields directly; the handful of private helpers that carry branches
 * ({@code classify}, {@code partition}, {@code randomIndex}, the two capacity doublings)
 * are reached through reflection so their outcomes can be asserted exactly.
 */
final class QuickHeapTestSupport {

    private QuickHeapTestSupport() {
    }

    /**
     * Builds a structurally valid heap with the given non-increasing pivots and one
     * value array per bucket ({@code pivots.length + 1} arrays). Capacities equal the
     * number of live elements in each bucket.
     */
    static QuickHeap heap(int[] pivots, int[]... buckets) {
        if (buckets.length != pivots.length + 1) {
            throw new IllegalArgumentException("need pivots.length + 1 buckets");
        }
        int np = pivots.length;
        int nb = np + 1;
        int slots = Math.max(8, nb);
        int total = 0;
        for (int[] bucket : buckets) {
            total += bucket.length;
        }
        QuickHeap h = new QuickHeap(0L);
        h.bucketData = new int[total];
        h.bucketStart = new int[slots];
        h.bucketCap = new int[slots];
        h.lens = new int[slots];
        h.pivots = new int[Math.max(128, np + 1)];
        System.arraycopy(pivots, 0, h.pivots, 0, np);
        int offset = 0;
        for (int b = 0; b < nb; b++) {
            h.bucketStart[b] = offset;
            h.bucketCap[b] = buckets[b].length;
            h.lens[b] = buckets[b].length;
            System.arraycopy(buckets[b], 0, h.bucketData, offset, buckets[b].length);
            offset += buckets[b].length;
        }
        h.nb = nb;
        h.np = np;
        h.size_ = total;
        return h;
    }

    /** One live element (equal to its pivot) in every non-bottom bucket, plus a bottom bucket. */
    static QuickHeap bottomHeap(long seed, int[] pivots, int[] bottomValues) {
        int[][] buckets = new int[pivots.length + 1][];
        for (int b = 0; b < pivots.length; b++) {
            buckets[b] = new int[] { pivots[b] };
        }
        buckets[pivots.length] = bottomValues;
        QuickHeap h = heap(pivots, buckets);
        h.state = seed;
        return h;
    }

    private static Method privateMethod(String name, Class<?>... parameterTypes) {
        try {
            Method m = QuickHeap.class.getDeclaredMethod(name, parameterTypes);
            m.setAccessible(true);
            return m;
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("missing private method " + name, e);
        }
    }

    static int classify(QuickHeap h, int x) {
        try {
            return (int) privateMethod("classify", int.class).invoke(h, x);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    static int randomIndex(QuickHeap h, int len) {
        try {
            return (int) privateMethod("randomIndex", int.class).invoke(h, len);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /**
     * Returns the index {@code randomIndex(len)} would choose for {@code seed} without
     * touching the state of the heap under test.
     */
    static int probeRandomIndex(long seed, int len) {
        return randomIndex(new QuickHeap(seed), len);
    }

    static int partition(QuickHeap h, int[] b, int len, int pidx, int[] moved) {
        try {
            return (int) privateMethod("partition", int[].class, int.class, int.class, int[].class, int.class)
                    .invoke(h, b, len, pidx, moved, Integer.MAX_VALUE);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    static void growBucketCapacity(QuickHeap h) {
        try {
            privateMethod("growBucketCapacity").invoke(h);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    static void growPivotCapacity(QuickHeap h) {
        try {
            privateMethod("growPivotCapacity").invoke(h);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
