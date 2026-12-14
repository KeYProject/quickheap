package edu.kit.quickheap;

/**
 * Throwaway static-core feasibility spike (design §6.5). Nothing here is merged.
 *
 * The eight spike items: static classify/append/partition; output encoding;
 * fresh-array growth; whole-heap multiset/snapshot; static randomIndex; and
 * the arithmetic facts randomIndex needs without the custom userTaclets1 layer.
 */
final class SpikeCore {

    static final long RNG_MULT = 6364136223846793005L;
    static final long RNG_ADD = 1442695040888963407L;

    private SpikeCore() {
    }

    // ------------------------------------------------------------------
    // 1. static classify (binary search on the pivots)
    // ------------------------------------------------------------------
    /*@ normal_behavior
      @   requires pivots != null && 0 <= np && np <= pivots.length;
      @   requires (\forall int i; 0 <= i && i + 1 < np; pivots[i] >= pivots[i + 1]);
      @   assignable \nothing;
      @   ensures 0 <= \result && \result <= np;
      @   ensures (\result == np) ==> (\forall int i; 0 <= i && i < np; pivots[i] > x);
      @   ensures (\result < np) ==> pivots[\result] <= x
      @       && (\forall int i; 0 <= i && i < \result; pivots[i] > x);
      @*/
    static int classify(int[] pivots, int np, int x) {
        int lo = 0;
        int hi = np;
        /*@ loop_invariant 0 <= lo && lo <= hi && hi <= np
          @   && np <= pivots.length
          @   && (\forall int i; 0 <= i && i < lo; pivots[i] > x)
          @   && (hi < np ==> pivots[hi] <= x)
          @   && (\forall int i; 0 <= i && i + 1 < np; pivots[i] >= pivots[i + 1]);
          @ assignable \nothing;
          @ decreases hi - lo;
          @*/
        while (lo < hi) {
            int mid = lo + (hi - lo) / 2;
            //@ assert lo <= mid && mid < hi && mid < pivots.length;
            if (pivots[mid] <= x) {
                hi = mid;
            } else {
                lo = mid + 1;
            }
        }
        return lo;
    }

    // ------------------------------------------------------------------
    // 2. static append (single-bucket multiset postcondition)
    // ------------------------------------------------------------------
    /*@ normal_behavior
      @   requires data != null && start != null && lens != null;
      @   requires 0 <= b && b < lens.length && b < start.length;
      @   requires 0 <= start[b] && 0 <= lens[b] && start[b] + lens[b] < data.length;
      @   assignable data[start[b] + lens[b]], lens[b];
      @   ensures lens[b] == \old(lens[b]) + 1;
      @   ensures data[\old(start[b] + lens[b])] == x;
      @   ensures (\forall int j; 0 <= j && j < \old(lens[b]);
      @             data[\old(start[b]) + j] == \old(data[\old(start[b]) + j]));
      @   ensures (\forall int v;
      @       (\sum int j; 0 <= j && j < lens[b]; (data[start[b] + j] == v ? 1 : 0))
      @       == \old((\sum int j; 0 <= j && j < lens[b]; (data[start[b] + j] == v ? 1 : 0)))
      @         + (v == x ? 1 : 0));
      @   ensures \result == size + 1;
      @*/
    static int append(int[] data, int[] start, int[] lens, int b, int x, int size) {
        data[start[b] + lens[b]] = x;
        lens[b] = lens[b] + 1;
        return size + 1;
    }

    // ------------------------------------------------------------------
    // 3. static partition (tiny arena, kept/moved/multiset contract)
    // ------------------------------------------------------------------
    /*@ normal_behavior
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
    static int partition(int[] b, int len, int pidx, int[] moved) {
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

    // ------------------------------------------------------------------
    // 4. output encoding: write a caller-supplied int[] out
    // ------------------------------------------------------------------
    /*@ normal_behavior
      @   requires out != null && out.length >= 1;
      @   assignable out[*];
      @   ensures out[0] == value;
      @   ensures \result == value;
      @*/
    static int writeOut(int[] out, int value) {
        out[0] = value;
        return value;
    }

    // ------------------------------------------------------------------
    // 5. fresh-array growth: return a new array, never store a reference
    // ------------------------------------------------------------------
    /*@ normal_behavior
      @   requires cap != null && 0 <= b && b < nb && nb <= cap.length;
      @   requires 0 <= cap[b];
      @   assignable \nothing;
      @   ensures \result != null && \result.length == cap.length;
      @   ensures \result[b] == 2 * cap[b];
      @   ensures (\forall int i; 0 <= i && i < cap.length && i != b;
      @            \result[i] == cap[i]);
      @*/
    static int[] grown(int[] cap, int nb, int b) {
        int ncap = 2 * cap[b];
        int[] out = new int[cap.length];
        /*@ loop_invariant 0 <= i && i <= cap.length
          @   && (\forall int t; 0 <= t && t < i;
          @        out[t] == (t == b ? ncap : cap[t]));
          @ assignable out[*];
          @ decreases cap.length - i;
          @*/
        for (int i = 0; i < cap.length; i++) {
            out[i] = (i == b) ? ncap : cap[i];
        }
        return out;
    }

    // ------------------------------------------------------------------
    // 6. whole-heap multiset/snapshot obligation (tiny arena)
    // ------------------------------------------------------------------
    /*@ normal_behavior
      @   requires data != null && start != null && lens != null && orig != null;
      @   requires 0 <= nb && nb <= lens.length && nb <= start.length
      @       && (\sum int b; 0 <= b && b < nb; lens[b]) <= orig.length;
      @   requires (\forall int b; 0 <= b && b < nb;
      @       0 <= lens[b] && 0 <= start[b] && start[b] + lens[b] <= data.length);
      @   requires (\sum int b; 0 <= b && b < nb;
      @       (\sum int j; 0 <= j && j < lens[b];
      @         (data[start[b] + j] == remove ? 1 : 0))) >= 1;
      @   assignable orig[*];
      @   ensures \result == (\sum int b; 0 <= b && b < nb; lens[b]) - 1;
      @   ensures (\forall int v;
      @       (\sum int i; 0 <= i && i < \result; (orig[i] == v ? 1 : 0))
      @       == (\sum int b; 0 <= b && b < nb;
      @             (\sum int j; 0 <= j && j < lens[b];
      @               (data[start[b] + j] == v ? 1 : 0)))
      @          - (v == remove ? 1 : 0));
      @*/
    static int wholeHeapSnapshot(int[] data, int[] start, int[] lens, int nb,
                                 int remove, int[] orig) {
        int total = 0;
        /*@ loop_invariant
          @   0 <= b && b <= nb && 0 <= total && total <= orig.length
          @   && total == (\sum int t; 0 <= t && t < b; lens[t])
          @   && (\forall int v;
          @        (\sum int i; 0 <= i && i < total; (orig[i] == v ? 1 : 0))
          @        == (\sum int t; 0 <= t && t < b;
          @             (\sum int j; 0 <= j && j < lens[t];
          @               (data[start[t] + j] == v ? 1 : 0))));
          @ assignable orig[*];
          @ decreases nb - b;
          @*/
        for (int b = 0; b < nb; b++) {
            /*@ loop_invariant
              @   0 <= j && j <= lens[b] && 0 <= total
              @   && total <= orig.length
              @   && (j < lens[b] ==> total < orig.length)
              @   && total == (\sum int t; 0 <= t && t < b; lens[t]) + j
              @   && (\forall int v;
              @        (\sum int i; 0 <= i && i < total; (orig[i] == v ? 1 : 0))
              @        == (\sum int t; 0 <= t && t < b;
              @             (\sum int q; 0 <= q && q < lens[t];
              @               (data[start[t] + q] == v ? 1 : 0)))
              @         + (\sum int q; 0 <= q && q < j;
              @             (data[start[b] + q] == v ? 1 : 0)));
              @ assignable orig[*];
              @ decreases lens[b] - j;
              @*/
            for (int j = 0; j < lens[b]; j++) {
                orig[total] = data[start[b] + j];
                total = total + 1;
            }
        }
        int idx = 0;
        /*@ loop_invariant
          @   0 <= idx && idx <= total
          @   && (\forall int i; 0 <= i && i < idx; orig[i] != remove)
          @   && total == (\sum int b2; 0 <= b2 && b2 < nb; lens[b2]);
          @ assignable \nothing;
          @ decreases total - idx;
          @*/
        while (idx < total && orig[idx] != remove) {
            idx = idx + 1;
        }
        //@ assert idx < total;
        int[] before = new int[total];
        /*@ loop_invariant
          @   0 <= i && i <= total
          @   && (\forall int t; 0 <= t && t < i; before[t] == orig[t]);
          @ assignable before[*];
          @ decreases total - i;
          @*/
        for (int i = 0; i < total; i++) {
            before[i] = orig[i];
        }
        /*@ loop_invariant
          @   idx <= k && k < total
          @   && (\forall int i; 0 <= i && i < idx; orig[i] == before[i])
          @   && (\forall int i; idx <= i && i < k; orig[i] == before[i + 1])
          @   && (\forall int i; k + 1 <= i && i < total; orig[i] == before[i]);
          @ assignable orig[*];
          @ decreases total - 1 - k;
          @*/
        for (int k = idx; k + 1 < total; k++) {
            orig[k] = orig[k + 1];
        }
        return total - 1;
    }

    // ------------------------------------------------------------------
    // 7. static randomIndex (deterministic-draw encoding)
    // ------------------------------------------------------------------
    /*@ normal_behavior
      @   requires 1 <= len && stateOut != null && stateOut.length >= 1;
      @   assignable stateOut[*];
      @   ensures 0 <= \result && \result < len;
      @   ensures stateOut[0] == state * RNG_MULT + RNG_ADD;
      @*/
    static int randomIndex(long state, int len, long[] stateOut) {
        long s = state * RNG_MULT + RNG_ADD;
        stateOut[0] = s;
        int r = (int) (s >>> 33);
        return r % len;
    }

    // ------------------------------------------------------------------
    // 8. arithmetic facts for item 7, without the custom userTaclets1 layer
    // ------------------------------------------------------------------
    /*@ normal_behavior
      @   requires stateOut != null && stateOut.length >= 1;
      @   assignable stateOut[*];
      @   ensures stateOut[0] == state * RNG_MULT + RNG_ADD;
      @   ensures 0 <= \result && \result <= 2147483647;
      @*/
    static int upper31(long state, long[] stateOut) {
        long s = state * RNG_MULT + RNG_ADD;
        stateOut[0] = s;
        return (int) (s >>> 33);
    }
}
