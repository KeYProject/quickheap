# JML Specification of `edu.kit.quickheap.QuickHeap` — Report

> **Superseded (2026-12-20).** This document describes the `QuickHeap` specification *before*
> its re-specification over a ghost sequence (2026-12-18). The current `QuickHeap` is fully
> verified (208 of 208 gate rows); see the [README status section](../README.md#verification-status-authoritative-2026-12-21)
> and [`verification/contract-overview.md`](verification/contract-overview.md). Kept as a record.

> **Scope.** This report covers `QuickHeap` (the SimdQuickHeap layout, partially verified).
> The fully verified `ClassicQuickHeap` is documented in
> [`classic-quickheap-verification.md`](classic-quickheap-verification.md).

This report explains the JML specification attached to
`src/main/java/edu/kit/quickheap/QuickHeap.java`. It describes the data model, the class
invariant conjunct by conjunct, every method contract (precondition, frame, postcondition),
the loop invariants, and the specification idioms that make the class tractable for the KeY
prover. The verification status and the remaining proof obligations are summarised at the end
(details in [`../verify/README.md`](../verify/README.md)).

Source of truth: the annotated Java file. Line references (`Lnnn`) point into
`QuickHeap.java`.

---

## 1. What the class is

`QuickHeap` is a min-order quick heap over `int` keys (the scalar SimdQuickHeap layout of
Breitling/Groot Koerkamp/Williams, ESA 2026, arXiv:2604.25681, derived from the QuickHeap of
Navarro & Paredes, *Algorithmica* 57:585–620, 2010). Duplicate keys are allowed.

Everything is stored in **flat int arrays**:

| field | role |
|---|---|
| `bucketData` | one `int[]` arena holding every bucket's elements |
| `bucketStart[b]`, `bucketCap[b]`, `lens[b]` | bucket `b` occupies `[bucketStart[b], bucketStart[b]+bucketCap[b])` in the arena and holds its first `lens[b]` slots |
| `pivots[0..np)` | non-increasing separators; `nb = np + 1` buckets |
| `nb`, `np`, `size_` | number of buckets, number of pivots, total element count |
| `state` | LCG state for the (deterministic) pivot source |

Bucket `b`'s elements are `>= pivots[b]` (if `b < np`) and `<= pivots[b-1]` (if `b > 0`); the
bottom bucket `nb-1` holds the globally smallest elements. `push` binary-searches the pivots to
find the bucket; `pop` drains the bottom bucket by random-pivot partitioning.

**Why flat arrays (a specification constraint).** KeY discharges the well-definedness of a
*primitive* array store (`arena[i] = x`) trivially, but it cannot close the store-WD goal for a
*freshly allocated reference* stored into an array slot (`bucketData[b] = new int[...]` needs
dynamic-type reasoning). A per-bucket `int[][]` layout would therefore block every helper proof.
Storing only `int` values in one flat arena removes that obligation class.

---

## 2. The class invariant

```jml
public invariant
  bucketData != null && bucketStart != null && bucketCap != null && lens != null && pivots != null
  && bucketData != bucketStart && bucketData != bucketCap && bucketData != lens
  && bucketData != pivots && bucketStart != bucketCap && bucketStart != lens
  && bucketStart != pivots && bucketCap != lens && bucketCap != pivots && lens != pivots
  && 0 <= np && nb == np + 1
  && bucketStart.length == bucketCap.length && bucketCap.length == lens.length
  && bucketStart.length >= nb && pivots.length >= np
  && (\forall int b; 0 <= b && b < nb;
       0 <= bucketStart[b] && 0 < bucketCap[b] && 0 <= lens[b]
       && lens[b] <= bucketCap[b]
       && bucketStart[b] + bucketCap[b] <= bucketData.length)
  && (\forall int b; 0 <= b && b + 1 < nb;
       bucketStart[b] + bucketCap[b] <= bucketStart[b + 1])
  && (\forall int i; 0 <= i && i + 1 < np; pivots[i] >= pivots[i + 1])
  && size_ == (\sum int b; 0 <= b && b < nb; lens[b])
  && (\forall int b; 0 <= b && b + 1 < nb; 1 <= lens[b])
  && (0 < size_ ==> 1 <= lens[nb - 1])
  && (size_ == 0 <==> (nb == 1 && lens[0] == 0));
```

Conjunct by conjunct:

1. **Non-nullity** of the five arrays — memory safety; every read of a field array is guarded.
2. **Pairwise distinctness** of the five arrays (10 inequalities) — no two bookkeeping arrays or
   the arena may alias, so writes through one cannot change another.
3. **Bookkeeping shape** — `np >= 0` and `nb = np + 1` (pivots separate exactly one more bucket
   than there are pivots).
4. **Parallel arrays** — the three per-bucket arrays have equal length.
5. **Live slots fit** — at least `nb` slots in the per-bucket arrays; at least `np` slots in
   `pivots`.
6. **Per-bucket region validity** — non-negative start, positive capacity, non-negative length,
   `lens[b] <= bucketCap[b]`, and the region lies inside `bucketData`.
7. **Region separation / order** — consecutive bucket regions are disjoint and increasing:
   `bucketStart[b]+bucketCap[b] <= bucketStart[b+1]`.
8. **Pivot monotonicity** — pivots are non-increasing.
9. **Size bookkeeping** — `size_` equals the sum of all bucket lengths (a single `\sum`, so KeY
   reasons about `size_` without nested element reads).
10. **Liveness of non-bottom buckets** — every bucket except the bottom one is non-empty.
11. **Bottom liveness** — a non-empty heap has a non-empty bottom bucket.
12. **Empty characterisation** — the heap is empty iff there is exactly one empty bucket.

### What is deliberately *not* in the invariant

The **element/pivot chain**

```
(\forall b < nb; \forall j < lens[b];
    pivots[b] <= bucketData[bucketStart[b]+j] <= pivots[b-1])
```

is intentionally excluded (see the note at L60–L69). KeY's class-invariant well-definedness
obligation cannot discharge the array-index WD of that nested element read: it does not assume
sibling invariant conjuncts, and `created` does not imply non-null, so including the chain blocks
*every* contract proof (even `size`/`isEmpty`). The chain is instead stated in full in the
operation contracts that reason about elements — chiefly `drainBottom` — keeping the
element-level structure fully specified where it is used.

---

## 3. Method contracts

All contracts are `normal_behavior`. Frames (`assignable`) are exact — there is no
`assignable \everything` anywhere.

### 3.1 Constructors (`L97–L133`)

```jml
// QuickHeap()
assignable nb, np, size_, state, bucketData, bucketStart, bucketCap, lens,
           bucketStart[*], bucketCap[*], lens[*], pivots, pivots[*];
ensures nb == 1 && np == 0 && size_ == 0
     && bucketData != null && bucketStart != null && bucketCap != null
     && lens != null && pivots != null
     && bucketStart.length >= 1 && bucketCap.length >= 1 && lens.length >= 1
     && pivots.length >= 1 && bucketData.length >= 1;
```

The default constructor delegates to `QuickHeap(long seed)`; the seeded one additionally
establishes the initial bucket layout

```jml
&& bucketStart[0] == 0 && bucketCap[0] == bucketData.length && lens[0] == 0;
```

so the post-state is the canonical empty heap: one bottom bucket covering the whole arena, no
pivots, `size_ = 0`.

### 3.2 Queries (`L135–L149`) — pure

```jml
// size()
assignable \nothing;
ensures \result == size_;

// isEmpty()
assignable \nothing;
ensures \result == (size_ == 0);
```

### 3.3 `push(int x)` (`L151–L166`)

```jml
assignable size_, lens[*], bucketData, bucketData[*], bucketStart, bucketCap;
ensures size_ == \old(size_) + 1;
ensures (\forall int v;
    (\sum int b2; 0 <= b2 && b2 < nb;
      (\sum int i; 0 <= i && i < lens[b2];
        (bucketData[bucketStart[b2] + i] == v ? 1 : 0)))
  == \old((\sum int b2; 0 <= b2 && b2 < nb;
        (\sum int i; 0 <= i && i < lens[b2];
          (bucketData[bucketStart[b2] + i] == v ? 1 : 0))))
     + (v == x ? 1 : 0));
```

The two-level `\sum` is a **multiset count**: the number of stored occurrences of each value `v`.
The postcondition says "one `x` was added, nothing else changed" — the exact content-preservation
property of insertion, without needing a heap model.

### 3.4 `pop()` and the `drainBottom()` helper (`L168–L352`)

```jml
// pop()
requires 0 < size_;
assignable state, nb, np, size_, bucketData[*], bucketStart, bucketCap, lens, pivots,
           bucketStart[*], bucketCap[*], lens[*], pivots[*];
ensures size_ == \old(size_) - 1;
```

`pop()` guards `size_ == 0` with an `IllegalArgumentException` (unreachable under the
precondition; the project is verified with `runtimeExceptions:ban`), then delegates to
`drainBottom()`.

`drainBottom()` is `@helper` and carries the full picture in its own contract:

- **requires**: the bookkeeping invariant and the element/pivot chain, **simplified under
  `0 < size_`**: every live bucket is non-empty (`\forall b < nb; 1 <= lens[b]`). The general
  clauses `(0 < size_ ==> 1 <= lens[nb-1])` and `(size_ == 0 <==> (nb == 1 && lens[0] == 0))`
  collapse/vanish exactly when `0 < size_` is assumed, so the helper precondition states the
  simplified form (`0 < size_` plus all-buckets-nonempty);
- **ensures**: the general invariant and chain (post-state `size_` may be 0) *plus*
  `size_ == \old(size_) - 1`;
- **assignable**: every counter, every array reference, and every array content it touches.

`@helper` suspends KeY's implicit "preserve the class invariant" obligation; the explicit
pre/postcondition carries it instead, so `pop()` re-establishes the invariant through this
contract. This is the mechanism that keeps the element-level chain usable without putting it in
the class invariant.

**Loops.** The outer `while (lens[nb-1] > 1)` invariant restates the invariant and chain, records
`0 <= np` and `size_ == origSize && 0 < origSize` (a snapshot, because `\old` is not allowed in
loop invariants), keeps every bucket non-empty (merged into the per-bucket quantifier:
`1 <= lens[b]` — under `size_ == origSize && 0 < origSize` the old conditional clauses were
vacuous/redundant), and `decreases lens[nb-1]` — termination is tied to the bottom bucket
shrinking. Four inner loops (copy the bottom bucket into `b`; the "nothing moved"
shift; write the kept prefix back; write the moved elements back) each carry an invariant with
their prefix-preservation `\forall` and an exact `assignable`.

The "nothing moved" case is the minimisation argument in code: if the partition moved nothing,
every element is `>= p`, so the pivot `p` is a global minimum and is returned directly.

### 3.5 `classify(int x)` (`L406–L435`) — pure

```jml
assignable \nothing;
ensures 0 <= \result && \result <= np;
ensures (\result == np) ==> (\forall int i; 0 <= i && i < np; pivots[i] > x);
ensures (\result < np) ==> pivots[\result] <= x
    && (\forall int i; 0 <= i && i < \result; pivots[i] > x);
```

`classify` returns the bucket index for `x`: the first `i < np` with `pivots[i] <= x`, else `np`.
The loop invariant (L419–L423) is the standard binary-search invariant plus the index-safety fact
needed for the array read:

```
0 <= lo && lo <= hi && hi <= np
&& np <= pivots.length                                  // pivots[mid] is in bounds
&& (\forall int i; 0 <= i && i < lo; pivots[i] > x)
&& (hi < np ==> pivots[hi] <= x)
&& (\forall int i; 0 <= i && i + 1 < np; pivots[i] >= pivots[i + 1]);
decreases hi - lo;
```

`np <= pivots.length` holds at entry and is preserved (the loop changes neither `np` nor `pivots`);
it is implied directly by the class invariant's `pivots.length >= np` and is restated here
because the prover does not always carry it into the loop body — without it the
*Index Out of Bounds* branch for `pivots[mid]` stays open. The body also carries a test assertion

```java
int mid = lo + (hi - lo) / 2;
//@ assert lo <= mid && mid < hi && mid < pivots.length;
```

which is discharged from the invariant and the loop guard `lo < hi` (using the `jdiv` range facts
of the arithmetic lemma layer). Together they close the index-safety obligation; the remaining
`classify` goals have a null-disjunction shape (a diagnostic classification, not a discharge).

### 3.6 `appendToBucket(int b, int x)` (`L437–L465`)

```jml
requires 0 <= b && b < nb
    && (b < np ==> pivots[b] <= x) && (0 < b ==> x <= pivots[b-1]);
assignable size_, lens[*], bucketData, bucketData[*], bucketStart, bucketCap;
ensures size_ == \old(size_) + 1;
ensures lens[b] == \old(lens[b]) + 1;
ensures bucketData[bucketStart[b] + \old(lens[b])] == x;
ensures (\forall int j; 0 <= j && j < \old(lens[b]);
         bucketData[bucketStart[b] + j] == \old(bucketData[\old(bucketStart[b]) + j]));
ensures (\forall int b2; 0 <= b2 && b2 < nb && b2 != b; lens[b2] == \old(lens[b2]));
ensures (\forall int v;  /* multiset count increase */ ... + (v == x ? 1 : 0));
```

The precondition is the **pivot-placement** condition: `x` belongs in bucket `b`. The
postcondition pins down the appended slot, preserves the old prefix (possibly at a moved start
after an arena growth), leaves other buckets' lengths unchanged, and increases the multiset count
by one `x`. If the bucket is full it first calls `growBucketArray(b)`.

### 3.7 Arena and bookkeeping growth

**`growBucketArray(int b)`** (`L467–L556`) — `requires 0 <= b && b < nb && 0 < bucketCap[b]`;
it doubles bucket `b`'s capacity by rebuilding the flat arena. The postcondition states:
capacity doubling for `b` (`bucketCap[b] == 2 * \old(bucketCap[b])`), other capacities and all
lengths unchanged, region validity and separation re-established, and — importantly —
**content preservation** `bucketData[newStart + i] == \old(bucketData[oldStart + i])` for every
live element. Its four/five loops build `newCap`, the total size, `newStart` via `\sum` prefix
offsets, and copy the elements, each with `\sum`-based invariants.

**`growBucketCapacity()`** (`L558–L591`) doubles `bucketStart`/`bucketCap`/`lens`, preserves live
entries, and keeps `nb`, `np`, `size_` unchanged.

**`growPivotCapacity()`** (`L593–L612`) doubles `pivots`, preserves live pivots, and keeps the
counters unchanged.

### 3.8 `randomIndex(int len)` (`L614–L626`)

```jml
requires 1 <= len;
assignable state;
ensures 0 <= \result && \result < len;
```

One LCG step (`state = state * RNG_MULT + RNG_ADD`) followed by the upper bits modulo `len`. The
postcondition is the range guarantee the drain loop needs; `state` is the only frame. (This is
the contract that needed the arithmetic lemma layer — see §6.)

### 3.9 `partition(int[] b, int len, int pidx, int[] moved)` (`L628–L690`) — `@helper`

```jml
requires 1 < len && len <= b.length && len <= moved.length
      && 0 <= pidx && pidx < len;
assignable b[*], moved[*];
ensures 1 <= \result && \result <= len;
ensures (\forall int j; 0 <= j && j < \result; b[j] >= \old(b[pidx]));
ensures (\forall int j; 0 <= j && j < len - \result; moved[j] <= \old(b[pidx]));
ensures (\forall int v;  /* multiset split conservation */ );
ensures (\exists int j; 0 <= j && j < len; \old(b[j]) < \old(b[pidx]))
        ==> \result < len;
```

`partition` splits `b[0..len)` around the pivot `b[pidx]`: the kept prefix `b[0..\result)` holds
the elements `>= pivot`, `moved` holds the strictly smaller ones, and the multiset is conserved.
The last clause guarantees **progress**: if any element is smaller than the pivot, then
`\result < len`, i.e. something was moved — this is what discharges the drain loop's
`decreases lens[nb-1]`.

Because `\old` is not usable inside loop invariants, the method first snapshots the input into
`orig` (L655–L664); the scan loop's invariant then reasons against `orig` with a multiset-split
equation and the `k + m == j` accounting.

---

## 4. Loops and termination

Every loop has a `decreases` clause and an invariant that is strong enough to be re-established:

| loop | measure |
|---|---|
| `drainBottom` outer | `lens[nb-1]` |
| drain: copy bottom bucket | `len - c` |
| drain: "nothing moved" shift | `len - 1 - j` |
| drain: write kept prefix | `kept - ck` |
| drain: write moved suffix | `movedLen - cm` |
| `classify` | `hi - lo` |
| `growBucketArray` (5 loops) | array length / `lens` |
| `growBucketCapacity`, `growPivotCapacity` | array length |
| `partition` scan | `len - j` |

---

## 5. Specification idioms (and why they exist)

- **Flat arena, primitive stores.** Only `int` values are stored in arrays; reference stores were
  ruled out by KeY's store-WD limitation (see §1).
- **Bookkeeping-only class invariant.** The invariant covers memory safety, layout, pivot
  monotonicity and size bookkeeping. It avoids nested element reads, which KeY cannot discharge
  as invariant WD.
- **Element/pivot chain in operation contracts.** The chain lives in `drainBottom`'s full
  pre/postcondition (and is established by `appendToBucket`'s pivot-placement precondition), so
  it is proved exactly where element reasoning happens.
- **`@helper` for private helpers.** `drainBottom` and `partition` are `@helper`: their explicit
  contracts carry the full invariant instead of KeY's implicit preservation obligation.
- **Snapshots instead of `\old` in loop invariants.** `origSize` (drain), `b`/`orig` (partition)
  capture pre-loop values because `\old` is not permitted in loop invariants.
- **Multiset `\sum`-counts for content preservation.** Insertion, append, and partition express
  "same multiset ± one element" with two-level `\sum` counts over `(… == v ? 1 : 0)`, without a
  heap/collection model.
- **Exact frames.** Each `assignable` lists precisely the counters, array references, and array
  regions a method writes; the README records these alongside the proofs.

---

## 6. Verification status and remaining obligations

The KeY gate (standard `Java Profile`, `verify/verify.sh`) reports **10 of 16 gate rows**
closed: 8/14 heap contracts (both constructors, `size`, `isEmpty`, `classify`,
`growPivotCapacity`, `growBucketCapacity`, `randomIndex`) plus the `splitSizeAt` and
`splitCountAt` bsum-split lemmas. Since 2026-12-16 no user taclets are loaded: the former
arithmetic trust layer contained false rules and was removed (see the top-level README, "Sound
gate"). The Lean model is in
[`../verify/lean/QuickHeapResiduals.lean`](../verify/lean/QuickHeapResiduals.lean).

The remaining obligations fall into two families (full breakdown, with line references, in
[`../verify/README.md`](../verify/README.md)):

1. **Null-disjunction goals** — the residual is printed as a succedent disjunction
   `select<int[]>(heap,self,#field)=null ∨ … ∨ self=null`, while the antecedent carries
   `created(...) = TRUE` / `wellFormed(heap)` facts. Reading it as the normal form of the branch
   hypotheses `field ≠ null ∧ … ∧ self ≠ null` (sequent identity `Γ ⊢ A ⟺ Γ, ¬A ⊢`) is a
   **diagnostic interpretation** (GoalViewer heuristic / normal-form argument), not a proof: the
   non-null hypotheses are not visibly in the antecedent, and the Lean file proves a tautology
   under *assumed* non-nullness rather than the actual residual. `classify` and `pop` therefore
   remain **open** on these goals; this does not establish that they are functional bugs.
2. **`\sum` / array-content clauses** — chiefly `appendToBucket` (`ensures` L444, append
   content), `growBucketArray` (L475–L485, content preservation and layout), `partition`
   (L642–L649, split and multiset), and `drainBottom` (postcondition block L220–L241, including
   `size_ = Σ lens` and the element/pivot chain). `push`'s multiset-postcondition (L155–L163) is
   in the same family.

On the standard profile there are **no JML well-definedness proof obligations** in this setup
(the bundled prover jar contains no WD profile). The null-disjunction goals are still open KeY
goals; calling them a null-hygiene artifact is a diagnostic reading, not a discharge.

---

## 7. Specification defects corrected on 2026-12-16

A re-audit of the JML against the implementation and the helper contracts found and fixed:

1. **Wrong loop variable in two `growBucketArray` loop invariants.** The invariant for the loop
   over `bb2` wrote `bb1` in every formula and in `decreases`, and the invariant for the loop over
   `bb3` wrote `bb2`. Both referred to the previous loop's (out-of-scope) variable, so the
   invariant did not constrain the actual induction variable and the initial-validity obligation
   was false in general. Fixed to `bb2` and `bb3`.
2. **Vacuous/redundant clauses in `drainBottom`'s helper contract.** Under the precondition
   `0 < size_`, `(0 < size_ ==> 1 <= lens[nb-1])` is just `1 <= lens[nb-1]`, and
   `(size_ == 0 <==> (nb == 1 && lens[0] == 0))` reduces to `!(nb == 1 && lens[0] == 0)` (and is
   implied by the other liveness facts). The same happened in the outer loop invariant under
   `size_ == origSize && 0 < origSize`. Both blocks now state the per-bucket fact `1 <= lens[b]`
   directly; under the precondition every live bucket is non-empty.
3. **Missing `0 <= np` in the `drainBottom` loop invariant.** The requires and ensures carry
   `0 <= np && nb == np + 1`, but the loop invariant stated only `nb == np + 1`. Without
   `0 <= np`, the post-loop `if (np > 0) … else lens[0] = 0` cannot conclude `np == 0` in the
   else branch. Added.
4. **Inconsistent pivot capacity bound.** The class invariant claimed `pivots.length >= nb`, while
   `drainBottom`'s helper requires/ensures and `isHealthy()` use `pivots.length >= np`. The
   implementation only maintains `pivots.length >= np`: `drainBottom` grows `pivots` when
   `np >= pivots.length` *before* writing `pivots[np]`, so after the increment `np <= pivots.length`
   holds, while `nb = np + 1` can exceed `pivots.length` transiently in the loop and on the
   `movedLen == 0` early return. The class invariant now states `pivots.length >= np` (matching the
   helper contract and `isHealthy`), and `classify`'s loop invariant was relaxed from
   `np < pivots.length` to `np <= pivots.length` (which still gives `mid < pivots.length` for
   `mid < hi <= np`).
5. **Progress clause of `partition`.** The clause was written
   `(\forall int j; 0 <= j && j < len; \old(b[j]) < \old(b[pidx]) ==> \result < len)`; since
   the consequent does not mention `j`, this only says something because `len > 1` makes the domain
   non-empty. Rewritten with the intended explicit existential:
   `(\exists int j; 0 <= j && j < len; \old(b[j]) < \old(b[pidx])) ==> \result < len`.
