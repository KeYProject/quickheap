package edu.kit.quickheap;

import org.junit.jupiter.api.Test;

import java.util.PriorityQueue;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the min-order QuickHeap.
 * Each test is named after the production break it would catch.
 */
class QuickHeapTest {

    @Test void emptyAfterConstruction() {
        QuickHeap h = new QuickHeap();
        assertEquals(0, h.size());
        assertTrue(h.isEmpty());
    }

    @Test void pushThenPopReturnsIt() {
        QuickHeap h = new QuickHeap();
        h.push(7);
        assertEquals(7, h.pop());
        assertEquals(0, h.size());
        assertTrue(h.isEmpty());
    }

    @Test void popReturnsMinimumOfPushedValues() {
        QuickHeap h = new QuickHeap();
        h.push(3);
        h.push(1);
        h.push(2);
        assertEquals(1, h.pop());
        assertEquals(2, h.pop());
        assertEquals(3, h.pop());
    }

    @Test void minValueIsReturnedFirst() {
        QuickHeap h = new QuickHeap();
        h.push(Integer.MIN_VALUE);
        h.push(Integer.MAX_VALUE);
        h.push(0);
        h.push(42);
        assertEquals(Integer.MIN_VALUE, h.pop());
        assertEquals(0, h.pop());
        assertEquals(42, h.pop());
        assertEquals(Integer.MAX_VALUE, h.pop());
    }

    @Test void duplicateValuesFine() {
        QuickHeap h = new QuickHeap();
        h.push(5);
        h.push(5);
        h.push(5);
        assertEquals(5, h.pop());
        assertEquals(5, h.pop());
        assertEquals(5, h.pop());
    }

    @Test void allEqualBucketTerminates() {
        QuickHeap h = new QuickHeap(1L);
        for (int i = 0; i < 10_000; i++) h.push(7);
        for (int i = 0; i < 10_000; i++) assertEquals(7, h.pop());
        assertTrue(h.isEmpty());
    }

    @Test void descendingPushes() {
        QuickHeap h = new QuickHeap();
        for (int i = 10_000; i >= 1; i--) h.push(i);
        for (int i = 1; i <= 10_000; i++) assertEquals(i, h.pop());
        assertTrue(h.isEmpty());
    }

    @Test void ascendingPushes() {
        QuickHeap h = new QuickHeap();
        for (int i = 1; i <= 10_000; i++) h.push(i);
        for (int i = 1; i <= 10_000; i++) assertEquals(i, h.pop());
        assertTrue(h.isEmpty());
    }

    @Test void popOnEmptyThrows() {
        QuickHeap h = new QuickHeap();
        assertThrows(IllegalArgumentException.class, h::pop);
    }

    @Test void interleavedPushPopKeepsOrder() {
        QuickHeap h = new QuickHeap(42L);
        PriorityQueue<Integer> ref = new PriorityQueue<>();
        Random r = new Random(1234L);
        for (int i = 0; i < 10_000; i++) {
            if (ref.isEmpty() || r.nextBoolean()) {
                int v = r.nextInt(1000);
                h.push(v);
                ref.add(v);
            } else {
                assertEquals((int) ref.poll(), h.pop());
            }
            assertEquals(ref.size(), h.size());
        }
        while (!ref.isEmpty()) {
            assertEquals((int) ref.poll(), h.pop());
        }
        assertTrue(h.isEmpty());
    }
}
