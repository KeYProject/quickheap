package edu.kit.quickheap;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Structural invariants: {@link QuickHeap#isHealthy()} must hold after every
 * mutation, and {@code size()} must match the caller-visible element count.
 */
class QuickHeapStructureTest {

    @Test
    void healthyAfterEveryPushAndPop() {
        long[] seeds = { 0L, 1L, 42L, 0xDEADBEEFL };
        int[] domains = { 2, 10, 1000 };
        for (long seed : seeds) {
            for (int domain : domains) {
                QuickHeap h = new QuickHeap(seed);
                Random r = new Random(seed ^ domain);
                int live = 0;
                for (int i = 0; i < 50_000; i++) {
                    if (live == 0 || r.nextInt(2) == 0) {
                        int v;
                        switch (r.nextInt(6)) {
                            case 0: v = Integer.MIN_VALUE; break;
                            case 1: v = Integer.MAX_VALUE; break;
                            case 2: v = 0; break;
                            default: v = r.nextInt(domain);
                        }
                        h.push(v);
                        live++;
                    } else {
                        h.pop();
                        live--;
                    }
                    assertTrue(h.isHealthy(), "unhealthy after op " + i);
                    assertEquals(live, h.size(), "size mismatch after op " + i);
                }
            }
        }
    }

    @Test
    void healthyAcrossFillAndDrainCycles() {
        QuickHeap h = new QuickHeap(7L);
        for (int cycle = 0; cycle < 5; cycle++) {
            for (int i = 0; i < 100_000; i++) {
                h.push(cycle * 10_000 + (i % 100));
            }
            while (!h.isEmpty()) {
                h.pop();
                assertTrue(h.isHealthy());
            }
            assertTrue(h.isHealthy());
            assertEquals(0, h.size());
        }
    }
}
