package edu.kit.quickheap;

/**
 * A min-order QuickHeap over {@code int} keys in the original layout of Navarro &amp; Paredes
 * (Algorithmica 57:585-620, 2010), written for full functional verification with KeY.
 *
 * <p><b>Layout.</b> The live elements are {@code a[first..last)}. A stack of pivot positions
 * {@code s[0..ns)} records where earlier partitions left their pivots; positions strictly
 * decrease along the stack ({@code s[0]} is the rightmost, {@code s[ns-1]} the leftmost pivot).
 * Every pivot separates the live elements: everything to its left is {@code <=} it and
 * everything to its right is {@code >=} it. The bottom segment {@code a[first..s[ns-1])} thus
 * holds the smallest elements.
 *
 * <p><b>pop</b> runs incremental quickselect: while no pivot sits at {@code first}, it
 * partitions the bottom segment around a random element and pushes the pivot's final position.
 * A pivot at {@code first} is a minimum; it is removed by advancing {@code first}.
 *
 * <p><b>push</b> appends the key and lets it sink left past every pivot that is larger,
 * moving each such pivot one cell to the right.
 *
 * <p><b>Verification design.</b> Every element move is a {@link #swap}, whose contract says the
 * live contents are the old contents with two entries swapped. KeY's counting rules for
 * {@code seqPerm} turn that into multiset preservation, so the public contracts can state
 * {@code \dl_seqPerm} of the abstract contents {@code (\seq_def int q; first; last; a[q])}.
 * The ordering invariant is stated pairwise (no induction needed).
 */
public final class ClassicQuickHeap {

    /** Initial capacity of the element array. */
    static final int INIT_CAP = 16;
    /** Default seed for the pseudo-random pivot source. */
    static final long DEFAULT_SEED = 0x9E3779B97F4A7C15L;

    private static final long RNG_MULT = 6364136223846793005L;
    private static final long RNG_ADD = 1442695040888963407L;

    /** Element storage; the live elements are {@code a[first..last)}. */
    /*@ spec_public @*/ private int[] a;
    /*@ spec_public @*/ private int first;
    /*@ spec_public @*/ private int last;
    /** Pivot positions; {@code s[0..ns)} is live and strictly decreasing. */
    /*@ spec_public @*/ private int[] s;
    /*@ spec_public @*/ private int ns;
    /** State of the seeded LCG pivot source. */
    /*@ spec_public @*/ private long state;
    /** Abstract contents (verification only): the live elements in array order. */
    //@ public ghost \seq elems;

    /*@ public invariant a != null && s != null && a != s;
      @ public invariant 0 <= first && first <= last && last <= a.length;
      @ public invariant s.length == a.length && 0 <= ns && ns <= last - first;
      @ public invariant (\forall int k; 0 <= k && k < ns; first <= s[k] && s[k] < last);
      @ public invariant (\forall int k, l; 0 <= k && k < l && l < ns; s[l] + (l - k) <= s[k]);
      @ public invariant (\forall int k; 0 <= k && k < ns;
      @     (\forall int i; first <= i && i < last;
      @         (i < s[k] ==> a[i] <= a[s[k]]) && (s[k] < i ==> a[s[k]] <= a[i])));
      @ public invariant elems.length == last - first && (\forall int q; first <= q && q < last; elems[q - first] == a[q]);
      @ accessible \inv: a, a[*], s, s[*], first, last, ns, elems;
      @*/

    /** Constructs an empty heap with the default seed. */
    /*@ public normal_behavior
      @   ensures elems == \seq_empty;
      @   ensures \fresh(a) && \fresh(s);
      @*/
    public ClassicQuickHeap() {
        this(DEFAULT_SEED);
    }

    /** Constructs an empty heap whose pivot sequence is seeded with {@code seed}. */
    /*@ public normal_behavior
      @   ensures elems == \seq_empty;
      @   ensures \fresh(a) && \fresh(s);
      @*/
    public ClassicQuickHeap(long seed) {
        a = new int[INIT_CAP];
        s = new int[INIT_CAP];
        first = 0;
        last = 0;
        ns = 0;
        state = seed;
        //@ set elems = \seq_empty;
    }

    /** Returns the number of stored elements. */
    /*@ public normal_behavior
      @   ensures \result == elems.length;
      @   assignable \strictly_nothing;
      @*/
    public int size() {
        return last - first;
    }

    /** Returns {@code true} iff the heap holds no elements. */
    /*@ public normal_behavior
      @   ensures \result <==> elems.length == 0;
      @   assignable \strictly_nothing;
      @*/
    public boolean isEmpty() {
        return first == last;
    }

    /** Inserts {@code x}. */
    /*@ public normal_behavior
      @   requires elems.length < Integer.MAX_VALUE / 4;
      @   ensures \dl_seqPerm(elems, \seq_concat(\old(elems), \seq_singleton(x)));
      @   assignable a, a[*], first, last, s, s[*], elems;
      @*/
    public void push(int x) {
        if (last == a.length) {
            grow();
        }
        a[last] = x;
        last++;
        //@ set elems = \seq_concat(elems, \seq_singleton(x));
        int pos = last - 1;
        int k = 0;
        /*@ loop_invariant 0 <= k && k <= ns && first <= pos && pos < last && a[pos] == x;
          @ loop_invariant elems.length == last - first && (\forall int q; first <= q && q < last; elems[q - first] == a[q]);
          @ loop_invariant \dl_seqPerm(elems, \seq_concat(\old(elems), \seq_singleton(x)));
          @ loop_invariant (\forall int j; 0 <= j && j < ns; first <= s[j] && s[j] < last);
          @ loop_invariant (\forall int j, l; 0 <= j && j < l && l < ns; s[l] + (l - j) <= s[j]);
          @ loop_invariant (\forall int j; 0 <= j && j < k; pos < s[j] && x < a[s[j]]);
          @ loop_invariant (\forall int j; k <= j && j < ns; s[j] < pos);
          @ loop_invariant (\forall int j; 0 <= j && j < ns;
          @     (\forall int i; first <= i && i < last && i != pos;
          @         (i < s[j] ==> a[i] <= a[s[j]]) && (s[j] < i ==> a[s[j]] <= a[i])));
          @ assignable a[first .. last - 1], s[0 .. ns - 1], elems;
          @ decreases ns - k;
          @*/
        while (k < ns && a[s[k]] > x) {
            int sp = s[k];
            swap(pos, sp + 1);
            swap(sp, sp + 1);
            s[k] = sp + 1;
            pos = sp;
            k++;
        }
    }

    /**
     * Removes and returns a minimal element.
     *
     * @throws IllegalArgumentException if the heap is empty
     */
    /*@ public normal_behavior
      @   requires elems.length > 0;
      @   requires first < last; // implied by the invariant; closes the empty branch at once
      @   ensures \dl_seqPerm(\old(elems), \seq_concat(\seq_singleton(\result), elems));
      @   ensures (\forall int i; 0 <= i && i < elems.length; \result <= (\bigint) elems[i]);
      @   assignable a[*], first, s[*], ns, state, elems;
      @*/
    public int pop() {
        if (first == last) {
            throw new IllegalArgumentException("empty");
        }
        /*@ loop_invariant \invariant_for(this);
          @ loop_invariant first < last && last == \old(last) && first == \old(first);
          @ loop_invariant \dl_seqPerm(\old(elems), elems);
          @ assignable a[*], s[*], ns, state, elems;
          @ decreases (ns == 0 ? last : s[ns - 1]) - first;
          @*/
        while (ns == 0 || s[ns - 1] != first) {
            int hi = ns == 0 ? last : s[ns - 1];
            int pidx = first + randomIndex(hi - first);
            pivotFacts();
            int p = partition(hi, pidx);
            pushPivot(p);
        }
        return removeMin();
    }

    /** Removes the pivot at {@code first}, which is a minimum, and returns it. */
    /*@ private normal_behavior
      @   requires 0 < ns && s[ns - 1] == first;
      @   ensures \old(elems) == \seq_concat(\seq_singleton(\result), elems);
      @   ensures (\forall int i; 0 <= i && i < elems.length; \result <= (\bigint) elems[i]);
      @   assignable first, ns, elems;
      @*/
    private int removeMin() {
        pivotFacts();
        contentsAsSeq();
        int x = a[first];
        //@ assert (\forall int i; first < i && i < last; x <= a[i]);
        //@ assert elems == \seq_concat(\seq_singleton(x), (\seq_def int q; first + 1; last; a[q]));
        //@ set elems = (\seq_def int q; first + 1; last; a[q]);
        first++;
        ns--;
        return x;
    }

    /**
     * Verification lemma (no code): consequences of the class invariant about the leftmost
     * pivot {@code s[ns-1]}, each a single instance of an invariant quantifier.
     */
    /*@ private normal_behavior
      @   ensures 0 < ns ==> (\forall int k; 0 <= k && k < ns;
      @       s[ns - 1] <= s[k] && a[s[ns - 1]] <= a[s[k]]);
      @   ensures 0 < ns ==> (\forall int k; 0 <= k && k < ns - 1; s[ns - 1] < s[k]);
      @   ensures 0 < ns ==> (\forall int i; first <= i && i < s[ns - 1]; a[i] <= a[s[ns - 1]]);
      @   ensures 0 < ns ==> (\forall int i; s[ns - 1] < i && i < last; a[s[ns - 1]] <= a[i]);
      @   assignable \strictly_nothing;
      @*/
    private void pivotFacts() {
    }

    /** Verification lemma (no code): the coupling invariant as one sequence equation. */
    /*@ private normal_behavior
      @   ensures elems == (\seq_def int q; first; last; a[q]);
      @   assignable \strictly_nothing;
      @*/
    private void contentsAsSeq() {
    }

    /**
     * Partitions the bottom segment {@code a[first..hi)} around {@code a[pidx]} and returns the
     * pivot's final position {@code p}: afterwards {@code a[first..p) <= a[p] <= a(p..last)}.
     */
    /*@ private normal_behavior
      @   requires first <= pidx && pidx < hi && hi <= last;
      @   requires hi == (ns == 0 ? last : s[ns - 1]);
      @   requires (\forall int k; 0 <= k && k < ns; hi <= s[k] && a[hi] <= a[s[k]]);
      @   requires ns > 0 ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
      @   ensures first <= \result && \result < hi;
      @   ensures (\forall int i; first <= i && i < \result; a[i] <= a[\result]);
      @   ensures (\forall int i; \result < i && i < last; a[\result] <= a[i]);
      @   ensures \dl_seqPerm(\old(elems), elems);
      @   assignable a[first .. hi - 1], elems;
      @*/
    private int partition(int hi, int pidx) {
        swap(pidx, hi - 1);
        int pv = a[hi - 1];
        int store = first;
        /*@ loop_invariant first <= store && store <= j && j <= hi - 1 && a[hi - 1] == pv;
          @ loop_invariant (\forall int i; first <= i && i < store; a[i] < pv);
          @ loop_invariant (\forall int i; store <= i && i < j; pv <= a[i]);
          @ loop_invariant ns > 0 ==> (\forall int i; first <= i && i < hi; a[i] <= a[hi]);
          @ loop_invariant elems.length == last - first && (\forall int q; first <= q && q < last; elems[q - first] == a[q]);
          @ loop_invariant \dl_seqPerm(\old(elems), elems);
          @ assignable a[first .. hi - 1], elems;
          @ decreases hi - 1 - j;
          @*/
        for (int j = first; j < hi - 1; j++) {
            if (a[j] < pv) {
                swap(store, j);
                store++;
            }
        }
        swap(store, hi - 1);
        return store;
    }

    /** Pushes a new leftmost pivot position {@code p}. */
    /*@ private normal_behavior
      @   requires first <= p && p < (ns == 0 ? last : s[ns - 1]);
      @   requires (\forall int i; first <= i && i < p; a[i] <= a[p]);
      @   requires (\forall int i; p < i && i < last; a[p] <= a[i]);
      @   ensures ns == \old(ns) + 1 && s[ns - 1] == p;
      @   ensures (\forall int k; 0 <= k && k < \old(ns); s[k] == \old(s[k]));
      @   assignable s[ns], ns;
      @*/
    private void pushPivot(int p) {
        //@ assert 0 < ns ==> s[ns - 1] + (ns - 1) <= s[0];
        //@ assert 0 < ns ==> (\forall int k; 0 <= k && k < ns; s[ns - 1] + (ns - 1 - k) <= s[k]);
        s[ns] = p;
        ns++;
    }

    /**
     * Moves the live elements to the front of larger arrays, shifting the pivot positions by
     * {@code -first}.
     */
    /*@ private normal_behavior
      @   requires last == a.length && last - first < Integer.MAX_VALUE / 4;
      @   ensures last < a.length && last - first == \old(last - first);
      @   assignable a, s, first, last;
      @*/
    private void grow() {
        int n = last - first;
        int[] b = new int[2 * n + INIT_CAP];
        int[] t = new int[2 * n + INIT_CAP];
        /*@ loop_invariant 0 <= i && i <= n && b.length == 2 * n + INIT_CAP
          @   && (\forall int q; 0 <= q && q < i; b[q] == a[first + q]);
          @ assignable b[*];
          @ decreases n - i;
          @*/
        for (int i = 0; i < n; i++) {
            b[i] = a[first + i];
        }
        /*@ loop_invariant 0 <= k && k <= ns && t.length == 2 * n + INIT_CAP
          @   && (\forall int j; 0 <= j && j < k; t[j] == s[j] - first);
          @ assignable t[*];
          @ decreases ns - k;
          @*/
        for (int k = 0; k < ns; k++) {
            t[k] = s[k] - first;
        }
        a = b;
        s = t;
        last = n;
        first = 0;
    }

    /** Swaps two live elements. */
    /*@ private normal_behavior
      @   requires a != null && 0 <= first && first <= last && last <= a.length;
      @   requires first <= i && i < last && first <= j && j < last;
      @   requires elems.length == last - first && (\forall int q; first <= q && q < last; elems[q - first] == a[q]);
      @   ensures a[i] == \old(a[j]) && a[j] == \old(a[i]);
      @   ensures elems == \dl_seqSwap(\old(elems), i - first, j - first);
      @   ensures elems.length == last - first && (\forall int q; first <= q && q < last; elems[q - first] == a[q]);
      @   assignable a[i], a[j], elems;
      @*/
    private /*@ helper @*/ void swap(int i, int j) {
        int t = a[i];
        a[i] = a[j];
        a[j] = t;
        //@ set elems = \dl_seqSwap(elems, i - first, j - first);
    }

    /**
     * Random index in {@code [0, len)}: an LCG step on {@link #state}, then the upper 31 bits
     * reduced into range.
     */
    /*@ private normal_behavior
      @   requires 1 <= len;
      @   ensures 0 <= \result && \result < len;
      @   assignable state;
      @*/
    private int randomIndex(int len) {
        state = state * RNG_MULT + RNG_ADD;
        int r = (int) (state >>> 33);
        return Math.floorMod(r, len);
    }
}
