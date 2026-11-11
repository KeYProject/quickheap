package edu.kit.quickheap;

/**
 * A min-order QuickHeap over {@code int} keys — the scalar SimdQuickHeap layout
 * of Breitling/Groot Koerkamp/Williams (ESA 2026, arXiv:2604.25681), derived
 * from the QuickHeap of Navarro &amp; Paredes (Algorithmica 57:585-620, 2010).
 *
 * <p>Layout: a non-increasing array of pivots {@code pivots[0] >= ... >= pivots[np-1]}
 * separates {@code nb = np + 1} buckets stored in {@code bucketData}. Every element
 * of bucket {@code b}: is {@code >= pivots[b]} (if {@code b < np}) and
 * {@code <= pivots[b-1]} (if {@code b > 0}); the bottom bucket {@code nb-1} holds the
 * globally smallest elements. Duplicate keys are allowed.
 *
 * <p>Operations: {@link #push(int)} classifies the element with a binary search on the
 * pivots and appends it to the right bucket; {@link #pop()} partitions the bottom bucket
 * (random pivot, smaller elements moved into a fresh bottom bucket) until it holds a single
 * element, which — by the pivot/bucket chain — is a global minimum, then removes it. If a
 * partition moves nothing, the pivot itself is already a minimum and is returned immediately.
 *
 * <p>This class is written against Java 11 language features and plain arrays so the JML
 * specifications added to it can be verified by the KeY prover (see {@code verify/}).
 */
public final class QuickHeap {


    //@ public invariant
    //@   bucketData != null && lens != null && pivots != null
    //@   && 0 <= np && nb == np + 1
    //@   && bucketData.length >= nb && lens.length >= nb && pivots.length >= np
    //@   && (\forall int b; 0 <= b && b < nb;
    //@        bucketData[b] != null && 0 <= lens[b] && lens[b] <= bucketData[b].length)
    //@   && (\forall int i; 0 <= i && i + 1 < np; pivots[i] >= pivots[i+1])
    //@   && (\forall int b; 0 <= b && b < nb;
    //@        (\forall int j; 0 <= j && j < lens[b];
    //@          (b < np ==> (pivots[b] <= bucketData[b][j]))
    //@          && (0 < b ==> (bucketData[b][j] <= pivots[b-1]))))
    //@   && size_ == (\sum int b; 0 <= b && b < nb; lens[b])
    //@   && (\forall int b; 0 <= b && b + 1 < nb; 1 <= lens[b])
    //@   && (0 < size_ ==> 1 <= lens[nb - 1])
    //@   && (size_ == 0 <==> (nb == 1 && lens[0] == 0));

    /** Default seed for the pseudo-random pivot source. */
    static final long DEFAULT_SEED = 0x9E3779B97F4A7C15L;

    private static final long RNG_MULT = 6364136223846793005L;
    private static final long RNG_ADD = 1442695040888963407L;

    // ---- state (package-private so tests may introspect; KeY reasons in-class) ----
    /** One buffer per bucket; only slots {@code [0, nb)} are live. */
    int[][] bucketData;
    /** Number of stored elements per bucket: {@code 0 <= lens[b] <= bucketData[b].length}. */
    int[] lens;
    /** Number of live buckets; invariant {@code nb == np + 1}. */
    int nb;
    /** Non-increasing pivots; only slots {@code [0, np)} are live. */
    int[] pivots;
    /** Number of live pivots. */
    int np;
    /** Total element count: {@code size_ == \sum lens[b]}. */
    int size_;
    /** State of the seeded xorshift/LCG pivot source. */
    long state;

    /** Constructs an empty heap with the default seed. */
    //@ public normal_behavior
    //@   assignable nb, np, size_, state, bucketData, lens, pivots, lens[*], pivots[*];
    //@   ensures nb == 1 && np == 0 && size_ == 0 && bucketData.length >= 1 && lens.length >= 1
    //@       && pivots.length >= 1 && bucketData != null && lens != null && pivots != null;
    public QuickHeap() {
        this(DEFAULT_SEED);
    }

    /** Constructs an empty heap whose pivot sequence is seeded with {@code seed}. */
    //@ public normal_behavior
    //@   assignable nb, np, size_, state, bucketData, lens, pivots, lens[*], pivots[*];
    //@   ensures nb == 1 && np == 0 && size_ == 0 && bucketData.length >= 1 && lens.length >= 1
    //@       && pivots.length >= 1 && bucketData != null && lens != null && pivots != null;
    public QuickHeap(long seed) {
        bucketData = new int[1][0];
        bucketData[0] = new int[16];
        lens = new int[1];
        nb = 1;
        pivots = new int[128];
        np = 0;
        size_ = 0;
        state = seed;
    }

    /** Returns the number of stored elements. */
    //@ public normal_behavior
    //@   assignable \nothing;
    //@   ensures \result == size_;
    public int size() {
        return size_;
    }

    /** Returns {@code true} iff the heap holds no elements. */
    //@ public normal_behavior
    //@   assignable \nothing;
    //@   ensures \result == (size_ == 0);
    public boolean isEmpty() {
        return size_ == 0;
    }

    /** Inserts {@code x}. */
    /*@ public normal_behavior
      @   assignable \everything;
      @   ensures size_ == \old(size_) + 1;
      @   ensures (\forall int v;
      @       (\sum int b2; 0 <= b2 && b2 < nb;
      @         (\sum int i; 0 <= i && i < lens[b2]; (bucketData[b2][i] == v ? 1 : 0)))
      @       == \old((\sum int b2; 0 <= b2 && b2 < nb;
      @         (\sum int i; 0 <= i && i < lens[b2]; (bucketData[b2][i] == v ? 1 : 0))))
      @         + (v == x ? 1 : 0));
      @*/
    public void push(int x) {
        appendToBucket(classify(x), x);
    }

    /**
     * Removes and returns a minimal element.
     *
     * @throws IllegalStateException if the heap is empty
     */
    //@ public normal_behavior
    //@   requires 0 < size_;
    //@   assignable \everything;
    //@   ensures size_ == \old(size_) - 1;
    public int pop() {
        if (size_ == 0) {
            throw new IllegalArgumentException("empty");
        }
        return drainBottom();
    }

    /**
     * The drain phase of {@link #pop()}: while the bottom bucket holds more than one
     * element, partition it (moving the small side into a fresh bottom bucket below a new
     * pivot) until it holds exactly one, then remove that element and decrement
     * {@code size_}. The loop is factored into this non-public helper because the
     * pre/postconditions (which may use {@code \old}) carry the whole picture — loop
     * invariants may not use {@code \old}. The {@code helper} annotation suspends KeY's
     * implicit invariant obligation; the explicit clauses below carry it instead, so
     * {@code pop()} re-establishes the class invariant through this contract.
     */
    //@ helper
    /*@ private normal_behavior
      @   requires bucketData != null && lens != null && pivots != null
      @       && 0 <= np && nb == np + 1
      @       && bucketData.length >= nb && lens.length >= nb && pivots.length >= np
      @       && (\forall int b; 0 <= b && b < nb;
      @            bucketData[b] != null && 0 <= lens[b] && lens[b] <= bucketData[b].length)
      @       && (\forall int i; 0 <= i && i + 1 < np; pivots[i] >= pivots[i+1])
      @       && (\forall int b; 0 <= b && b < nb;
      @            (\forall int j; 0 <= j && j < lens[b];
      @              (b < np ==> (pivots[b] <= bucketData[b][j]))
      @              && (0 < b ==> (bucketData[b][j] <= pivots[b-1]))))
      @       && size_ == (\sum int b; 0 <= b && b < nb; lens[b])
      @       && (\forall int b; 0 <= b && b + 1 < nb; 1 <= lens[b])
      @       && (0 < size_ ==> 1 <= lens[nb - 1])
      @       && (size_ == 0 <==> (nb == 1 && lens[0] == 0))
      @       && 0 < size_;
      @   assignable \everything;
      @   ensures bucketData != null && lens != null && pivots != null
      @       && 0 <= np && nb == np + 1
      @       && bucketData.length >= nb && lens.length >= nb && pivots.length >= np
      @       && (\forall int b; 0 <= b && b < nb;
      @            bucketData[b] != null && 0 <= lens[b] && lens[b] <= bucketData[b].length)
      @       && (\forall int i; 0 <= i && i + 1 < np; pivots[i] >= pivots[i+1])
      @       && (\forall int b; 0 <= b && b < nb;
      @            (\forall int j; 0 <= j && j < lens[b];
      @              (b < np ==> (pivots[b] <= bucketData[b][j]))
      @              && (0 < b ==> (bucketData[b][j] <= pivots[b-1]))))
      @       && size_ == (\sum int b; 0 <= b && b < nb; lens[b])
      @       && (\forall int b; 0 <= b && b + 1 < nb; 1 <= lens[b])
      @       && (0 < size_ ==> 1 <= lens[nb - 1])
      @       && (size_ == 0 <==> (nb == 1 && lens[0] == 0))
      @       && size_ == \old(size_) - 1;
      @*/
    private int drainBottom() {
        int origSize = size_;
        /*@ loop_invariant
          @   bucketData != null && lens != null && pivots != null
          @   && 0 <= np && nb == np + 1
          @   && bucketData.length >= nb && lens.length >= nb && pivots.length >= np
          @   && (\forall int b; 0 <= b && b < nb;
          @        bucketData[b] != null && 0 <= lens[b] && lens[b] <= bucketData[b].length)
          @   && (\forall int i; 0 <= i && i + 1 < np; pivots[i] >= pivots[i+1])
          @   && (\forall int b; 0 <= b && b < nb;
          @        (\forall int j; 0 <= j && j < lens[b];
          @          (b < np ==> (pivots[b] <= bucketData[b][j]))
          @          && (0 < b ==> (bucketData[b][j] <= pivots[b-1]))))
          @   && size_ == (\sum int b; 0 <= b && b < nb; lens[b])
          @   && (\forall int b; 0 <= b && b + 1 < nb; 1 <= lens[b])
          @   && (0 < size_ ==> 1 <= lens[nb - 1])
          @   && (size_ == 0 <==> (nb == 1 && lens[0] == 0))
          @   && size_ == origSize && 0 < origSize
          @   && 1 <= lens[nb - 1];
          @ assignable \everything;
          @ decreases lens[nb - 1];
          @*/
        while (lens[nb - 1] > 1) {
            int len = lens[nb - 1];
            int[] b = bucketData[nb - 1];
            int pidx = randomIndex(len);
            int p = b[pidx];
            int[] moved = new int[len];
            int kept = partition(b, len, pidx, moved);
            int movedLen = len - kept;
            if (movedLen == 0) {
                // Partition moved nothing: every element is >= p (equal ones only before the
                // pivot), so p is a minimum of the bottom bucket — hence a global minimum.
                int[] ob = new int[len];
                /*@ loop_invariant 0 <= c && c <= len && ob.length == len
                  @   && (\forall int t; 0 <= t && t < c; ob[t] == b[t]);
                  @ assignable ob[*];
                  @ decreases len - c;
                  @*/
                for (int c = 0; c < len; c++) {
                    ob[c] = b[c];
                }
                /*@ loop_invariant
                  @   0 <= pidx && pidx <= j && j + 1 <= len && ob.length == len
                  @   && (\forall int t; 0 <= t && t < pidx; b[t] == ob[t])
                  @   && (\forall int t; pidx <= t && t < j; b[t] == ob[t + 1])
                  @   && (\forall int t; j <= t && t < len; b[t] == ob[t])
                  @   && (0 < np ==>
                  @       (\forall int t; 0 <= t && t < len; ob[t] <= pivots[np - 1]));
                  @ assignable b[*];
                  @ decreases len - 1 - j;
                  @*/
                for (int j = pidx; j + 1 < len; j++) {
                    b[j] = b[j + 1];
                }
                lens[nb - 1] = len - 1;
                size_--;
                return p;
            }
            lens[nb - 1] = kept;
            if (nb >= bucketData.length) {
                growBucketCapacity();
            }
            bucketData[nb] = moved;
            lens[nb] = movedLen;
            nb++;
            if (np >= pivots.length) {
                growPivotCapacity();
            }
            pivots[np] = p;
            np++;
        }
        int x = bucketData[nb - 1][0];
        if (np > 0) {
            nb--;
            np--;
        } else {
            lens[0] = 0;
        }
        size_--;
        return x;
    }

    /**
     * Structural sanity check mirroring the JML class invariant: bucket/pivot indexing,
     * non-increasing pivots, the pivot/bucket chain inequalities, the size bookkeeping,
     * and liveness of every non-bottom bucket.
     */
    boolean isHealthy() {
        if (nb != np + 1) {
            return false;
        }
        if (nb > bucketData.length || nb > lens.length || np > pivots.length) {
            return false;
        }
        for (int i = 0; i + 1 < np; i++) {
            if (pivots[i] < pivots[i + 1]) {
                return false;
            }
        }
        long sum = 0;
        for (int b = 0; b < nb; b++) {
            if (bucketData[b] == null) {
                return false;
            }
            if (lens[b] < 0 || lens[b] > bucketData[b].length) {
                return false;
            }
            sum += lens[b];
            for (int j = 0; j < lens[b]; j++) {
                int e = bucketData[b][j];
                if (b < np && e < pivots[b]) {
                    return false;
                }
                if (b > 0 && e > pivots[b - 1]) {
                    return false;
                }
            }
            if (b + 1 < nb && lens[b] < 1) {
                return false;
            }
        }
        if (sum != size_) {
            return false;
        }
        return size_ != 0 || (nb == 1 && lens[0] == 0);
    }

    /**
     * Returns the index of the bucket {@code x} belongs to: the first index
     * {@code i < np} with {@code pivots[i] <= x}, or {@code np} (bottom) if none.
     */
    //@ private normal_behavior
    //@   assignable \nothing;
    //@   ensures 0 <= \result && \result <= np;
    //@   ensures (\result == np) ==> (\forall int i; 0 <= i && i < np; pivots[i] > x);
    //@   ensures (\result < np) ==> pivots[\result] <= x
    //@       && (\forall int i; 0 <= i && i < \result; pivots[i] > x);
    private int classify(int x) {
        int lo = 0;
        int hi = np;
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            if (pivots[mid] <= x) {
                hi = mid;
            } else {
                lo = mid + 1;
            }
        }
        return lo;
    }

    /** Appends {@code x} to bucket {@code b}, growing the bucket array if needed. */
    /*@ private normal_behavior
      @   requires 0 <= b && b < nb
      @       && (b < np ==> pivots[b] <= x) && (0 < b ==> x <= pivots[b-1]);
      @   assignable size_, lens[*], bucketData[b], bucketData[b][*];
      @   ensures size_ == \old(size_) + 1;
      @   ensures lens[b] == \old(lens[b]) + 1;
      @   ensures bucketData[b] != null
      @       && 0 <= \old(lens[b]) && \old(lens[b]) < bucketData[b].length
      @       && bucketData[b][\old(lens[b])] == x;
      @   ensures (\forall int j; 0 <= j && j < \old(lens[b]);
      @            bucketData[b][j] == \old(bucketData[b][j]));
      @   ensures (\forall int b2; 0 <= b2 && b2 < nb && b2 != b;
      @            lens[b2] == \old(lens[b2]));
      @   ensures (\forall int v;
      @       (\sum int b2; 0 <= b2 && b2 < nb;
      @         (\sum int i; 0 <= i && i < lens[b2]; (bucketData[b2][i] == v ? 1 : 0)))
      @       == \old((\sum int b2; 0 <= b2 && b2 < nb;
      @         (\sum int i; 0 <= i && i < lens[b2]; (bucketData[b2][i] == v ? 1 : 0))))
      @         + (v == x ? 1 : 0));
      @*/
    private void appendToBucket(int b, int x) {
        if (lens[b] == bucketData[b].length) {
            growBucketArray(b);
        }
        bucketData[b][lens[b]] = x;
        lens[b]++;
        size_++;
    }

    /** Doubles the array backing bucket {@code b}, preserving its content. */
    /*@ private normal_behavior
      @   requires 0 <= b && b < nb && bucketData[b] != null;
      @   assignable bucketData[b];
      @   ensures bucketData[b] != null
      @       && bucketData[b].length == 2 * \old(bucketData[b].length);
      @   ensures lens[b] == \old(lens[b]) && lens[b] <= bucketData[b].length;
      @   ensures (\forall int i; 0 <= i && i < \old(bucketData[b].length);
      @            bucketData[b][i] == \old(bucketData[b][i]));
      @*/
    private void growBucketArray(int b) {
        int old = bucketData[b].length;
        int[] a = new int[2 * old];
        /*@ loop_invariant 0 <= i && i <= old && a.length == 2 * old
          @   && bucketData[b] != null && bucketData[b].length == old
          @   && (\forall int t; 0 <= t && t < i; a[t] == \old(bucketData[b][t]));
          @ assignable a[*];
          @ decreases old - i;
          @*/
        for (int i = 0; i < old; i++) {
            a[i] = bucketData[b][i];
        }
        bucketData[b] = a;
    }

    /** Doubles the outer bucket arrays, preserving all live buckets and lengths. */
    /*@ private normal_behavior
      @   assignable bucketData, lens;
      @   ensures bucketData.length == 2 * \old(bucketData.length)
      @       && lens.length == 2 * \old(lens.length);
      @   ensures nb == \old(nb) && np == \old(np) && size_ == \old(size_);
      @   ensures (\forall int i; 0 <= i && i < nb;
      @            bucketData[i] == \old(bucketData[i]) && lens[i] == \old(lens[i]));
      @*/
    private void growBucketCapacity() {
        int n = 2 * bucketData.length;
        int[][] nbuckets = new int[n][0];
        int[] nlens = new int[n];
        /*@ loop_invariant 0 <= i && i <= bucketData.length
          @   && nbuckets.length == n && nlens.length == n
          @   && (\forall int t; 0 <= t && t < i;
          @       nbuckets[t] == \old(bucketData[t]) && nlens[t] == \old(lens[t]))
          @   && (\forall int t; i <= t && t < n; nlens[t] == 0);
          @ assignable nbuckets[*], nlens[*];
          @ decreases bucketData.length - i;
          @*/
        for (int i = 0; i < bucketData.length; i++) {
            nbuckets[i] = bucketData[i];
            nlens[i] = lens[i];
        }
        bucketData = nbuckets;
        lens = nlens;
    }

    /** Doubles the pivot array, preserving the live pivots. */
    /*@ private normal_behavior
      @   assignable pivots;
      @   ensures pivots.length == 2 * \old(pivots.length);
      @   ensures nb == \old(nb) && np == \old(np) && size_ == \old(size_);
      @   ensures (\forall int i; 0 <= i && i < np; pivots[i] == \old(pivots[i]));
      @*/
    private void growPivotCapacity() {
        int n = 2 * pivots.length;
        int[] npivots = new int[n];
        /*@ loop_invariant 0 <= i && i <= pivots.length && npivots.length == n
          @   && (\forall int t; 0 <= t && t < i; npivots[t] == \old(pivots[t]));
          @ assignable npivots[*];
          @ decreases pivots.length - i;
          @*/
        for (int i = 0; i < pivots.length; i++) {
            npivots[i] = pivots[i];
        }
        pivots = npivots;
    }

    /**
     * Random pivot index in {@code [0, len)}: an LCG step on {@link #state}, then the
     * upper 31 bits taken modulo {@code len}. Correct for any {@code len > 0}.
     */
    //@ private normal_behavior
    //@   requires 1 <= len;
    //@   assignable state;
    //@   ensures 0 <= \result && \result < len;
    private int randomIndex(int len) {
        state = state * RNG_MULT + RNG_ADD;
        int r = (int) (state >>> 33);
        return r % len;
    }

    /**
     * Partitions bucket {@code b[0..len)} around pivot {@code b[pidx]} (snapshotted first).
     * Elements that are {@code < p}, or equal to {@code p} stored after index {@code pidx},
     * are moved to {@code moved}; all others are compacted into {@code b[0..\res)}. The pivot
     * element itself is always kept.
     *
     * @return the number of kept elements {@code k}; the caller derives the number of moved
     *         elements as {@code len - k}.
     */
    //@ helper
    /*@ private normal_behavior
      @   requires 1 < len && len <= b.length && len <= moved.length
      @       && 0 <= pidx && pidx < len;
      @   assignable b[*], moved[*];
      @   ensures 1 <= \result && \result <= len;
      @   ensures (\forall int j; 0 <= j && j < \result; b[j] >= \old(b[pidx]));
      @   ensures (\forall int j; 0 <= j && j < len - \result; moved[j] <= \old(b[pidx]));
      @   ensures (\forall int v;
      @       (\sum int j; 0 <= j && j < \result; (b[j] == v ? 1 : 0))
      @     + (\sum int j; 0 <= j && j < len - \result; (moved[j] == v ? 1 : 0))
      @     == (\sum int j; 0 <= j && j < len; (\old(b[j]) == v ? 1 : 0)));
      @   ensures (\forall int j; 0 <= j && j < len;
      @       \old(b[j]) < \old(b[pidx]) ==> \result < len);
      @*/
    private int partition(int[] b, int len, int pidx, int[] moved) {
        // Snapshot of the pre-partition input; the scan loop reasons against it (KeY's
        // \old is not usable inside loop invariants, and b is mutated in place).
        int[] orig = new int[len];
        /*@ loop_invariant
          @   0 <= c && c <= len && orig.length == len
          @   && (\forall int t; 0 <= t && t < c; orig[t] == b[t]);
          @ assignable orig[*];
          @ decreases len - c;
          @*/
        for (int c = 0; c < len; c++) {
            orig[c] = b[c];
        }
        int p = b[pidx];
        int k = 0;
        int m = 0;
        /*@ loop_invariant
          @   0 <= j && j <= len && 0 <= k && k <= j && 0 <= m && m <= j && k + m == j
          @   && p == orig[pidx]
          @   && (\forall int t; 0 <= t && t < k; b[t] >= p)
          @   && (\forall int t; 0 <= t && t < m; moved[t] <= p)
          @   && (\forall int t; j <= t && t < len; b[t] == orig[t])
          @   && (\forall int t; 0 <= t && t < j && orig[t] < p; 1 <= m)
          @   && (\forall int v;
          @        (\sum int t; 0 <= t && t < k; (b[t] == v ? 1 : 0))
          @      + (\sum int t; 0 <= t && t < m; (moved[t] == v ? 1 : 0))
          @      == (\sum int t; 0 <= t && t < j; (orig[t] == v ? 1 : 0)));
          @ assignable b[*], moved[*];
          @ decreases len - j;
          @*/
        for (int j = 0; j < len; j++) {
            if (b[j] < p || (j > pidx && b[j] <= p)) {
                moved[m++] = b[j];
            } else {
                b[k++] = b[j];
            }
        }
        return k;
    }
}
