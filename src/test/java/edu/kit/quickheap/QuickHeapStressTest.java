package edu.kit.quickheap;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Degenerate and large workloads: sorted runs (deepest pivot chains), sawtooth,
 * monotone random walks, growth churn, and maximally duplicated keys. All pops
 * are compared against the sorted multiset of pushed values.
 */
class QuickHeapStressTest {

    @Test
    void ascendingMillion() {
        assertSortedPopOrder(intsAscending(1_000_000));
    }

    @Test
    void descendingMillion() {
        int[] ints = intsAscending(1_000_000);
        QuickHeap h = new QuickHeap(ints.length);
        for (int i = ints.length - 1; i >= 0; i--) {
            h.push(ints[i]);
        }
        for (int i = 0; i < ints.length; i++) {
            assertEquals(i, h.pop());
        }
        assertTrue(h.isEmpty());
    }

    @Test
    void sawtoothMillion() {
        int n = 1_000_000;
        int[] ints = new int[n];
        for (int i = 0; i < n; i++) {
            ints[i] = (i % 1000) * ((i / 2000) % 2 == 0 ? 1 : -1);
        }
        assertSortedPopOrder(ints);
    }

    @Test
    void monotoneRandomWalkMillion() {
        int n = 1_000_000;
        Random r = new Random(31L);
        int[] ints = new int[n];
        int v = 0;
        for (int i = 0; i < n; i++) {
            v += r.nextInt(20) - 9;       // small steps: near-monotone streams
            ints[i] = v;
        }
        assertSortedPopOrder(ints);
    }

    @Test
    void growthChurnReusesBuckets() {
        QuickHeap h = new QuickHeap(11L);
        for (int cycle = 0; cycle < 5; cycle++) {
            for (int i = 0; i < 100_000; i++) {
                h.push((i * 7) % 1_000 + cycle);
            }
            for (int i = 0; i < 100_000; i++) {
                h.pop();
            }
            assertTrue(h.isEmpty());
            assertTrue(h.isHealthy());
        }
    }

    @Test
    void millionEqualValues() {
        QuickHeap h = new QuickHeap(5L);
        for (int i = 0; i < 1_000_000; i++) {
            h.push(42);
        }
        for (int i = 0; i < 1_000_000; i++) {
            assertEquals(42, h.pop());
        }
        assertTrue(h.isEmpty());
    }

    private static int[] intsAscending(int n) {
        int[] ints = new int[n];
        for (int i = 0; i < n; i++) {
            ints[i] = i;
        }
        return ints;
    }

    private static void assertSortedPopOrder(int[] ints) {
        int[] sorted = ints.clone();
        Arrays.sort(sorted);
        QuickHeap h = new QuickHeap(ints.length);
        for (int v : ints) {
            h.push(v);
        }
        for (int i = 0; i < sorted.length; i++) {
            assertEquals(sorted[i], h.pop(), "expected sorted[" + i + "] at pop " + i);
        }
        assertTrue(h.isEmpty());
    }
}
