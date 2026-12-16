package edu.kit.quickheap;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.PriorityQueue;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Tests for {@link ClassicQuickHeap}: differential testing against {@link PriorityQueue}, plus a
 * reflective check of the JML class invariant (positions, pivot ordering, capacity) after every
 * operation.
 */
class ClassicQuickHeapTest {

    @Test
    void emptyHeap() {
        ClassicQuickHeap h = new ClassicQuickHeap();
        assertTrue(h.isEmpty());
        assertEquals(0, h.size());
        assertThrows(IllegalArgumentException.class, h::pop);
        checkInvariant(h);
    }

    @Test
    void sortsAscending() {
        ClassicQuickHeap h = new ClassicQuickHeap(7);
        int[] in = {5, 3, 9, 1, 1, 8, -4, 0, 3, Integer.MIN_VALUE, Integer.MAX_VALUE};
        for (int x : in) {
            h.push(x);
            checkInvariant(h);
        }
        assertFalse(h.isEmpty());
        int[] sorted = in.clone();
        java.util.Arrays.sort(sorted);
        for (int want : sorted) {
            assertEquals(want, h.pop());
            checkInvariant(h);
        }
        assertTrue(h.isEmpty());
    }

    @Test
    void matchesPriorityQueueAcrossSeedsAndDomains() {
        int[] domains = {3, 1000, Integer.MAX_VALUE};
        for (int seed = 0; seed < 30; seed++) {
            for (int dom : domains) {
                runOne(seed, dom, 20_000, seed < 3);
            }
        }
    }

    @Test
    void growsFromEveryOffset() {
        // pop-heavy phases advance `first`, so later growth must compact a shifted region
        ClassicQuickHeap h = new ClassicQuickHeap(1);
        PriorityQueue<Integer> pq = new PriorityQueue<>();
        Random r = new Random(1);
        for (int round = 0; round < 12; round++) {
            for (int i = 0; i < 40 * (round + 1); i++) {
                int v = r.nextInt(100);
                h.push(v);
                pq.add(v);
            }
            for (int i = 0; i < 30 * (round + 1); i++) {
                assertEquals(pq.poll().intValue(), h.pop());
            }
            checkInvariant(h);
        }
        while (!pq.isEmpty()) {
            assertEquals(pq.poll().intValue(), h.pop());
        }
        assertTrue(h.isEmpty());
    }

    private static void runOne(int seed, int dom, int steps, boolean checkEveryStep) {
        ClassicQuickHeap h = new ClassicQuickHeap(seed);
        PriorityQueue<Integer> pq = new PriorityQueue<>();
        Random r = new Random(seed * 31L + dom);
        for (int i = 0; i < steps; i++) {
            if (pq.isEmpty() || r.nextInt(3) < 2) {
                int v = dom == Integer.MAX_VALUE ? r.nextInt() : r.nextInt(dom);
                h.push(v);
                pq.add(v);
            } else {
                assertEquals(pq.poll().intValue(), h.pop(), "seed=" + seed + " step=" + i);
            }
            assertEquals(pq.size(), h.size());
            if (checkEveryStep) {
                checkInvariant(h);
            }
        }
        checkInvariant(h);
        while (!pq.isEmpty()) {
            assertEquals(pq.poll().intValue(), h.pop());
        }
        assertTrue(h.isEmpty());
    }

    /** Checks the JML class invariant of {@link ClassicQuickHeap} (minus the ghost field). */
    static void checkInvariant(ClassicQuickHeap h) {
        int[] a = (int[]) get(h, "a");
        int[] s = (int[]) get(h, "s");
        int first = (int) get(h, "first");
        int last = (int) get(h, "last");
        int ns = (int) get(h, "ns");
        assertTrue(a != null && s != null && a != s);
        assertTrue(0 <= first && first <= last && last <= a.length);
        assertEquals(a.length, s.length);
        assertTrue(0 <= ns && ns <= last - first);
        for (int k = 0; k < ns; k++) {
            assertTrue(first <= s[k] && s[k] < last, "pivot position in range");
            for (int l = k + 1; l < ns; l++) {
                assertTrue(s[l] + (l - k) <= s[k], "pivot gap");
            }
            for (int i = first; i < last; i++) {
                if (i < s[k]) {
                    assertTrue(a[i] <= a[s[k]], "left of pivot");
                }
                if (i > s[k]) {
                    assertTrue(a[s[k]] <= a[i], "right of pivot");
                }
            }
        }
    }

    private static Object get(Object o, String name) {
        try {
            Field f = ClassicQuickHeap.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException e) {
            fail(e);
            return null;
        }
    }
}
