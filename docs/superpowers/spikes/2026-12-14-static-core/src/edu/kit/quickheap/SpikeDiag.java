package edu.kit.quickheap;

/** Diagnostic probes for the spike (throwaway). */
final class SpikeDiag {
    static final long RNG_MULT = 6364136223846793005L;
    static final long RNG_ADD = 1442695040888963407L;

    private SpikeDiag() {
    }

    /*@ normal_behavior
      @   requires so != null && so.length >= 1;
      @   assignable so[*];
      @   ensures so[0] == v;
      @   ensures 0 <= \result && \result < 3;
      @*/
    static int writeLongRet2(long[] so, long v) {
        so[0] = v;
        return 1;
    }

    /*@ normal_behavior
      @   requires so != null && so.length >= 1;
      @   assignable so[*];
      @   ensures so[0] == state * RNG_MULT + RNG_ADD;
      @   ensures \result == 0;
      @*/
    static int advance(long state, long[] so) {
        so[0] = state * RNG_MULT + RNG_ADD;
        return 0;
    }

    /*@ normal_behavior
      @   requires 1 <= len;
      @   assignable \nothing;
      @   ensures 0 <= \result && \result < len;
      @*/
    static int drawIndex(long s, int len) {
        return ((int) (s >>> 33)) % len;
    }

    /*@ normal_behavior
      @   assignable \nothing;
      @   ensures 0 <= \result;
      @*/
    static int castOnly(long s) {
        return (int) (s >>> 33);
    }

    /*@ normal_behavior
      @   requires 1 <= len;
      @   assignable \nothing;
      @   ensures 0 <= \result && \result < len;
      @*/
    static int modOnly(int r, int len) {
        return r % len;
    }
}
