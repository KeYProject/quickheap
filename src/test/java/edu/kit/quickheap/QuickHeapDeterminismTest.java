package edu.kit.quickheap;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Determinism: the public behaviour of the heap is fully determined by the
 * multiset of pushed values — the seeded pivot source only affects internal
 * structure, never the pop sequence.
 */
class QuickHeapDeterminismTest {

    @Test
    void sameSeedSameInputSamePopSequence() {
        assertSamePopSequence(0xC0FFEEL, 0xC0FFEEL, 12345L);
    }

    /**
     * Different seeds must still produce the same pop sequence: a min-PQ's output
     * is the sorted push multiset, independent of pivot choices. Any divergence
     * here means one of the heaps returned a non-minimum.
     */
    @Test
    void differentSeedsSameInputSamePopSequence() {
        assertSamePopSequence(1L, 987654321L, 777L);
    }

    private static void assertSamePopSequence(long seedA, long seedB, long valueSeed) {
        QuickHeap a = new QuickHeap(seedA);
        QuickHeap b = new QuickHeap(seedB);
        Random rnd = new Random(valueSeed);
        int n = 100_000;
        for (int i = 0; i < n; i++) {
            // identical value stream into both heaps; duplicated values dominate
            int v = rnd.nextInt(200) + (rnd.nextInt(4) * 10_000) - 5_000;
            a.push(v);
            b.push(v);
        }
        assertEquals(a.size(), b.size());
        while (!a.isEmpty()) {
            assertEquals(b.pop(), a.pop());
        }
        assertTrue(b.isEmpty());
    }
}
