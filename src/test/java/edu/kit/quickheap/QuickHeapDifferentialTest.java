package edu.kit.quickheap;

import org.junit.jupiter.api.Test;

import java.util.PriorityQueue;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Randomized differential testing: {@link QuickHeap} vs
 * {@link java.util.PriorityQueue} over long interleaved push/pop workloads with
 * duplication bias and extreme/domain-sized values.
 */
class QuickHeapDifferentialTest {

    @Test
    void matchesPriorityQueueAcrossSeedsAndDomains() {
        int[] seeds = range(0, 50);
        int[] domains = { 10, 1000, Integer.MAX_VALUE };
        for (int seed : seeds) {
            for (int maxValExclusive : domains) {
                runOne(maxValExclusive, seed);
            }
        }
    }

    private static void runOne(int maxValExclusive, int seed) {
        QuickHeap h = new QuickHeap(seed);
        PriorityQueue<Integer> pq = new PriorityQueue<>();
        Random r = new Random(seed);
        int[] hot = new int[16];
        int hotSize = 0;
        int steps = 50_000;
        for (int i = 0; i < steps; i++) {
            boolean push = pq.isEmpty() || r.nextInt(3) < 2;
            if (push) {
                int v;
                if (hotSize > 0 && r.nextInt(3) == 0) {
                    // duplication bias: reuse a value from the hot set
                    v = hot[r.nextInt(hotSize)];
                } else {
                    v = (maxValExclusive == Integer.MAX_VALUE)
                            ? r.nextInt()
                            : r.nextInt(maxValExclusive);
                    if (hotSize < hot.length) {
                        hot[hotSize++] = v;
                    }
                }
                h.push(v);
                pq.add(v);
            } else {
                int got = h.pop();
                int want = pq.poll();
                assertEquals(want, got, "pop mismatch (seed=" + seed + ", step=" + i + ")");
            }
            assertEquals(pq.size(), h.size(), "size mismatch (seed=" + seed + ", step=" + i + ")");
        }
        // drain both and compare every remaining element
        while (!pq.isEmpty()) {
            assertEquals((int) pq.poll(), h.pop());
        }
        assertTrue(h.isEmpty());
    }

    private static int[] range(int from, int toExclusive) {
        int[] a = new int[toExclusive - from];
        for (int i = 0; i < a.length; i++) {
            a[i] = from + i;
        }
        return a;
    }
}
