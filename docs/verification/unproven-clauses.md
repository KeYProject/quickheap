# Postconditions and invariants that are not machine-proved — per method

> **Superseded (2026-12-20).** This document describes the `QuickHeap` specification *before*
> its re-specification over a ghost sequence (2026-12-18). The current `QuickHeap` is fully
> verified (208 of 208 gate rows); see the [README status section](../../README.md#verification-status-authoritative-2026-12-21)
> and [`verification/contract-overview.md`](contract-overview.md). Kept as a record.

> **Scope.** This audit covers `QuickHeap` (the SimdQuickHeap layout). Every contract of
> `ClassicQuickHeap` is closed; see
> [`../classic-quickheap-verification.md`](../classic-quickheap-verification.md).

**Date:** 2026-12-14
**Engine:** KeY 3.1.0-dev, `verify/tools/key-cli/key-cli.jar`
**Budget:** `KEY_MAX_STEPS=150000`, `KEY_GUARD_S=120` per row
**Gate:** `verify/verify.sh`, 16 rows = 14 heap contracts + `splitSizeAt` + `splitCountAt`
**Result of record:** 9 closed, 7 open, 0 error

This document lists, method by method and clause by clause, what the KeY gate does **not**
prove. Every clause is quoted from `src/main/java/edu/kit/quickheap/QuickHeap.java` and gets one
of four statuses:

| Label | Meaning |
|---|---|
| **PROVED** | discharged; no residual goal mentions the clause. |
| **NORMAL FORM** | residual goals for the clause are only `==> a = null`, `==> a = b`, or length/alias side conditions — the *normal form of the branch hypothesis* (`a != null`, arrays distinct). An assumption, not a functional obligation. |
| **FUNCTIONAL** | a genuine obligation for the clause is still open (a `\sum`/`bsum` split, an array content copy, a post-state frame). |
| **NOT SPECIFIED** | the property is absent from the contract, so it is not proved at all — a specification gap, not an engine failure. |

Residuals were not guessed. Every number below comes from parsing the saved proof trees
(`(opengoal …)` entries) and reading KeY's own `origin("ensures @ file QuickHeap.java @ line
N")` labels on each open goal. The attribution script is
`/home/tmp/opencode/classify_goals.py`; the reproduction commands are in §12.

### What the parse shows about the "null" residuals

In **every** open goal of every row, the succedent starts with the same 15 disjuncts:

```text
bucketStart = bucketData,  bucketData = bucketCap,  lens = bucketData,  pivots = bucketData,
bucketStart = bucketCap,   lens = bucketStart,      pivots = bucketStart,
lens = bucketCap,          pivots = bucketCap,      pivots = lens,          (10 pairwise distinctness)
bucketStart = null, bucketData = null, bucketCap = null, lens = null, pivots = null   (5 non-null)
```

plus, in 3 of the 22 `appendToBucket` goals and in all of `classify`/`pop`, `self = null`.
These 15–16 disjuncts are the class invariant's non-null/distinctness conjuncts in normal form.
They are **NORMAL FORM**, and they inflate the goal count without representing a functional gap.

---

## 1. Gate rows

| # | Contract | Status | Goals at 120 s | Residual attribution |
|---|---|---:|---:|---|
| 1 | `QuickHeap(long)` | closed | 0 | — |
| 2 | `QuickHeap()` | closed | 0 | — |
| 3 | `size()` | closed | 0 | — |
| 4 | `isEmpty()` | closed | 0 | — |
| 5 | `growPivotCapacity()` | closed | 0 | — |
| 6 | `growBucketCapacity()` | closed | 0 | — |
| 7 | `randomIndex(int)` | closed | 0 | arithmetic taclet layer |
| 8 | `splitSizeAt(int)` | closed | 0 | verification lemma |
| 9 | `splitCountAt(int)` | closed | 0 | verification lemma |
| 10 | `classify(int)` | open | 4 | **NORMAL FORM only** (15 disjuncts + `self = null`) |
| 11 | `pop()` | open | 2 | **NORMAL FORM only**; functional clauses NOT SPECIFIED |
| 12 | `appendToBucket(int,int)` | open | 22 | 19 **FUNCTIONAL** (multiset 8, prefix 1, other-lens 1, mixed 4, all-clause 1, invariant 4) |
| 13 | `push(int)` | open | 96 | **FUNCTIONAL**, one clause (multiset), ~85 near-duplicate goals |
| 14 | `growBucketArray(int)` | open | 16 | all 7 clauses + 4 invariants cited; residual dominated by **array-identity side conditions** (201 `= i_arr_N` disjuncts), content copy the genuinely functional part |
| 15 | `drainBottom()` | open | 164 | **FUNCTIONAL**: full structural block (4 871 mentions) + loop invariant |
| 16 | `partition(int[],int,int,int[])` | open | 471 | **FUNCTIONAL**: all 5 clauses (13 884–17 300 mentions each) + scan invariants |

---

## 1b. How many *distinct* obligations are behind the counts

The goal counts are not a count of distinct proof obligations. Comparing the 22/96/164/471
succedents after stripping KeY's `origin` labels:

| Row | Goals | Distinct shapes | Goals in duplicate groups | Largest duplicate group |
|---|---:|---:|---:|---:|
| `appendToBucket` | 22 | 15 | 12 | 3 |
| `push` | 96 | **10** | 90 | **84** |
| `growBucketArray` | 16 | **5** | 15 | 8 |
| `drainBottom` | 164 | 44 | 163 | 4 |
| `partition` | 471 | **21** | 470 | 66 |

So `push` is 10 obligations, one of them replicated 84 times; `partition` is 21 obligations,
one replicated 66 times. The large counts are branch/instantiation multiplication of a small
number of sequents, which is why "goal count" is a poor progress metric and why `push` should be
read as a single hard clause, not as 96 failures.

---

### `QuickHeap(long seed)`, `QuickHeap()`

```java
//@ ensures nb == 1 && np == 0 && size_ == 0 ...      // both
//@ ensures bucketStart[0] == 0 && bucketCap[0] == bucketData.length && lens[0] == 0;  // seeded
```

**PROVED**, including class-invariant establishment.

### `size()`, `isEmpty()`

```java
//@ ensures \result == size_;            // PROVED, assignable \nothing
//@ ensures \result == (size_ == 0);     // PROVED, assignable \nothing
```

### `growPivotCapacity()`, `growBucketCapacity()`

Doubling (`length == 2 * \old(length)`), live-entry copy, `nb`/`np`/`size_` unchanged, class
invariant re-established. All **PROVED**.

### `randomIndex(int len)`

```java
//@ requires 1 <= len;  assignable state;  ensures 0 <= \result && \result < len;
```

**PROVED**, relative to the documented trusted arithmetic layer in `verify/project.key`
(`jmod`/`jdiv` range facts plus one use-specific unsigned-shift instance for `state >>> 33`).
This is the only closed row whose proof is not pure first-order KeY arithmetic.

### `splitSizeAt(int b)`, `splitCountAt(int b)`

```java
//@ requires 0 <= b && b < nb;  assignable \nothing;
//@ ensures size_ == (\sum int i; 0 <= i && i < nb; lens[i])
//@     ==>  size_ == (\sum int i; 0 <= i && i < b; lens[i]) + lens[b]
//@                + (\sum int i; b + 1 <= i && i < nb; lens[i]);
```

plus the multiset-count analogue. Both **PROVED** in 1–2 s. They are one-step `bsum` splits at
the changed bucket and are called from `appendToBucket`.

---

## 3. `classify(int x)` — open, 4 goals, **NORMAL FORM only**

```java
//@ private normal_behavior  assignable \nothing;
//@ ensures 0 <= \result && \result <= np;
//@ ensures (\result == np) ==> (\forall int i; 0 <= i && i < np; pivots[i] > x);
//@ ensures (\result < np) ==> pivots[\result] <= x && (\forall int i; 0 <= i && i < \result; pivots[i] > x);
```

Measured: each of the 4 goals is **exactly** 10 pairwise-distinctness + 5 non-null + `self = null`;
there is **no** `ensures`-origin label and no `bsum`/content disjunct. So all three placement
clauses are proved modulo the class-invariant hypothesis.

| Clause | Status |
|---|---|
| `0 <= \result <= np` | **PROVED** (normal form only) |
| `\result == np ==> all pivots > x` | **PROVED** (normal form only) |
| `\result < np ==> pivots[\result] <= x && earlier > x` | **PROVED** (normal form only) |

**Specification gap (minor):** no `requires`; the contract relies on the class invariant for
`pivots.length >= np`. A reusable `classify` would need that `requires`.

---

## 4. `pop()` — open, 2 goals, **NORMAL FORM only**; functional clauses NOT SPECIFIED

```java
//@ requires 0 < size_;
//@ ensures size_ == \old(size_) - 1;
```

Measured: both goals are **exactly** 10 alias + 5 null + `self = null`, no clause origin.

| Clause | Status |
|---|---|
| `size_ == \old(size_) - 1` | **PROVED** (normal form only) |
| returns a global minimum of the pre-state | **NOT SPECIFIED** |
| returned value occurred in the pre-state | **NOT SPECIFIED** |
| multiset loses exactly one occurrence of the returned value | **NOT SPECIFIED** |
| element/pivot chain of the post-state | **NOT SPECIFIED** |

The row is mechanically open for normal-form reasons only, but the priority-queue obligation
is absent from the contract. Closing this row must **not** be reported as "pop is correct".

---

## 5. `appendToBucket(int b, int x)` — open, 22 goals

Contract (current `main` lines 452–470):

| Line | Clause | Status |
|---:|---|---|
| 456 | `size_ == \old(size_) + 1` | **PROVED** (via `splitSizeAt`); only in the aggregate goal |
| 457 | `lens[b] == \old(lens[b]) + 1` | **PROVED**; only in the aggregate goal |
| 458 | `bucketData[bucketStart[b] + \old(lens[b])] == x` | **PROVED**; only in the aggregate goal |
| 459 | prefix preservation `(\forall j < \old(lens[b]); …)` | **FUNCTIONAL** (1 goal: prefix alone; 4 mixed) |
| 461 | other buckets `(\forall b2 != b; lens[b2] == \old(lens[b2]))` | **FUNCTIONAL** (1 goal: other-lens alone; 4 mixed) |
| 463 | multiset `(\forall v; count(v) == \old(count(v)) + (v == x ? 1 : 0))` | **FUNCTIONAL** (8 goals) |

Measured attribution of the 22 goals (the cited line numbers are from the 2026-12-14 proof run,
seven lines higher than the current source; the clause text is unchanged):

| Goals | `ensures` line(s) cited | Reading |
|---|---|---|
| 1 | 463, 464, 465, 466, 468, 470 | aggregate post-state/heap-shape goal |
| 2–5 | 466, 468, 470 | mixed content goal; the only goals with a `length(…)` side condition, and with 19 `heapAfter_splitCountAt` terms |
| 6 | 466 | prefix clause alone |
| 7 | 468 | other-bucket `lens` alone |
| 8–15 | 470 | multiset clause (up to 47 `bsum` sub-terms) |
| 16–22 | none | class-invariant obligations; 18, 20, 22 are normal-form only |

Conclusion: `size_`, `lens[b]` and the store are effectively proved. The residual is the
**content** triple (prefix, other-`lens`, multiset) plus the class-invariant restatement — all of
it inside the **no-grow** branch. Within that branch the multiset clause needs a split *inside*
the bucket:
`bsum(i; 0 <= i <= lens[b]; d[start[b]+i] == v) == bsum(i; 0 <= i < lens[b]; …) +
(d[start[b]+lens[b]] == v ? 1 : 0)`.
`splitCountAt` splits the outer sum at bucket `b`; nothing yet splits the inner sum at the new
last element. That is the concrete missing shape, not an aliasing problem.

### The lemma calls leave an un-simplified anonymous heap (verified)

The dominating multiset goals are of the form

```text
bsum(b2; 0..nb; bsum(i; 0..lens[b2]; f(heapAfter_splitCountAt, …)))
  = 1 + bsum(b2; 0..nb; bsum(i; 0..lens[b2]; f(heap, …)))
```

i.e. the two sides read the *same* heap under two names. The antecedent contains, with origin
`assignable @ QuickHeap.java @ line 492`:

```text
anon(heapAfter_splitSizeAt, empty<Pair<Object,Field>>, anon_heap_splitCountAt)
  = heapAfter_splitCountAt
```

KeY applies each lemma's `assignable \nothing` by introducing an anonymous heap, but **never
simplifies `anon(h, empty, f) = h`**. Consequently there is no `heapAfter_splitCountAt = heap`
fact anywhere in the sequent, and any goal that mixes the two heap names is unprovable
regardless of budget. The 469 `heapAfter_splitCountAt` and 237 `heapAfter_splitSizeAt` references
in the append proof are this artifact.

Measured consequences:

- the split lemmas themselves close in 1–2 s, so the `bsum` rearrangement is not the problem;
- the *call* is what costs: the residual family is "same sum, two heap names";
- a `splitBucketAppend` last-element lemma (the missing inner split) does **not** help:
  written `i <= lens[b]` it leaves 8 goals, and rewritten as `i < lens[b] + 1` (which matches
  KeY's `bsum` bound shape) it **closes** — but `appendToBucket` then goes **22 → 25**, because the
  extra call adds another anonymous heap instead of removing the first one.

So the next change is not another lemma but **removing the lemma calls**: state the two splits as
pure `//@ assert`s of the `bsum` identities inside `appendToBucket`. An `assert` is proved at that
program point and becomes an antecedent; it introduces no method call and therefore no
`heapAfter_*` name.

Two corrections to earlier notes, both measured:

- **`growBucketArray` is neither inlined nor applied in this proof.** The append proof contains
  no `bb1..bb4`, `newStart`, `newCap`, `newData` (inlining) and **zero** occurrences of
  `heapAfter_growBucketArray` (modular contract use). So at the 120 s cap the prover has not
  exercised the full-bucket branch at all: all 22 goals come from the **no-grow** branch, and the
  grow-dependent obligations are not yet reached. Any claim that an inlined grow (or its
  fresh-array aliasing) causes the append residual is contradicted by the proof tree. The fixed
  `KEY_GUARD_S=120` cap, not the specification, is currently hiding the hard branch.
- **The frame is not defective.** `assignable size_, lens[*], bucketData, bucketData[*],
  bucketStart, bucketCap` is sufficient, but *not* for the earlier stated reason: in JML/KeY
  `assignable bucketStart` denotes the **field**, not its elements `bucketStart[*]`. It is adequate
  because `growBucketArray` only reassigns the three reference fields (`bucketData`,
  `bucketStart`, `bucketCap`) and never stores into elements of the old `bucketStart`/`bucketCap`;
  the only element stores in `appendToBucket` are into `bucketData[*]` and `lens[*]`, both listed.
  Adding the explicit `bucketStart[*]`, `bucketCap[*]` is unnecessary and was measured *worse*:
  append 22 → 29, push 96 → 98.

**Missing clause:** the element/pivot chain is not a postcondition, so callers cannot compose
the chain through `appendToBucket` (see §10).

---

## 6. `push(int x)` — open, 96 goals

```java
//@ assigns size_, lens[*], bucketData, bucketData[*], bucketStart, bucketCap;
//@ ensures size_ == \old(size_) + 1;
//@ ensures (\forall v; count(v) == \old(count(v)) + (v == x ? 1 : 0));
```

Measured: **every one of the 96 goals cites line 158** — the multiset clause — and nothing else.
The size clause does not appear. Goals 12–96 are near-duplicates of the same obligation
(disjunct counts 50–67), i.e. the same proof obligation re-derived in ~85 sibling branches, with
21 `heapAfter_appendToBucket` terms each.

| Clause | Status |
|---|---|
| `size_ == \old(size_) + 1` | **PROVED** |
| multiset shift | **FUNCTIONAL** — one obligation replicated across branches |
| element/pivot chain | **NOT SPECIFIED** |

So `push` has **one** unproved functional clause, not 96 problems: it is a
branch-multiplication/budget artifact. This is the cheapest functional row to attack by
reducing branches (see §13), not by changing the specification.

---

## 7. `growBucketArray(int b)` — open, 16 goals

Precondition `0 <= b && b < nb && 0 < bucketCap[b]` (the last conjunct exists because the class
invariant was tightened from `0 <= bucketCap[b]`).

| Clause | Status |
|---|---|
| `bucketData != null && bucketStart != null && bucketCap != null` | **PROVED** |
| `bucketCap[b] == 2 * \old(bucketCap[b])` | **FUNCTIONAL** |
| `(\forall b2 != b; bucketCap[b2] == \old(bucketCap[b2]))` | **FUNCTIONAL** |
| `(\forall b2; lens[b2] == \old(lens[b2]))` | **FUNCTIONAL** |
| region bounds `0 <= bucketStart[b2] && 0 <= bucketCap[b2] && … <= bucketData.length` | **FUNCTIONAL** |
| region separation `bucketStart[b2]+bucketCap[b2] <= bucketStart[b2+1]` | **FUNCTIONAL** |
| content copy `bucketData[bucketStart[b2]+i] == \old(bucketData[\old(bucketStart[b2])+i])` | **FUNCTIONAL** |

Measured: all 16 goals carry 10 alias + 5 null; each cites 6 of the 7 clauses plus one to four of
the four loop invariants (`newCap` construction, `total` accumulation, `newStart` offsets,
`newData` copy). The 16 goals collapse to only **5 distinct shapes** (largest group 8), so this
is a small obligation set, not a combinatorial explosion.

An important qualification: across the 16 goals there are **201** disjuncts of the shape
`field = i_arr_N` / `i_arr_N = i_arr_M` (12–13 per goal) and **zero** such disjuncts in the
`appendToBucket` proof. Those are array-identity witnesses — the negated form of the class
invariant's pairwise-distinctness conjunct — so a large share of this row is *distinctness side
condition*, not content. The genuinely functional part is the region placement, the region
separation and the content copy (`bucketData[newStart[b2]+i] == \old(bucketData[\old(bucketStart[b2])+i])`).
`growBucketArray` is also the row where `length(…)` side conditions are real: up to **54**
occurrences per goal.

Asserting the fresh arrays' distinctness once, right after the three allocations, was measured and
does not help: 16 → **17** goals (the assert becomes its own goal).

---

## 8. `drainBottom()` — open, 164 goals

Measured: 4 871 goal mentions of the `ensures` block (proof-run line 226) and 9 243 mentions of
the full structural `requires` (line 200); 114 mentions of the loop invariant (line 253) and 123 of
the `assignable` block (line 278). No `heapAfter` terms, 42 `length(…)` side conditions.
(After the 2026-12-16 specification corrections these blocks are at lines 223/200/250/271; the
clauses are unchanged apart from the simplification described in docs/jml-specification.md §7.)

| Clause group | Status |
|---|---|
| 5 non-null arrays | **PROVED** |
| 10 pairwise distinctness inequalities | **FUNCTIONAL** (normal-form side after re-layout) |
| `0 <= np && nb == np + 1` | **PROVED** |
| length equalities / `>= nb` / `pivots.length >= np` | **FUNCTIONAL** |
| per-bucket bounds incl. `0 < bucketCap[b]`, `lens[b] <= bucketCap[b]`, inside arena | **FUNCTIONAL** |
| region separation | **FUNCTIONAL** |
| pivot monotonicity | **FUNCTIONAL** (pivot removal shifts the region) |
| element/pivot chain, both bounds | **FUNCTIONAL** |
| `size_ == (\sum b < nb; lens[b])` | **FUNCTIONAL** |
| non-bottom liveness `1 <= lens[b]` | **FUNCTIONAL** |
| bottom liveness `0 < size_ ==> 1 <= lens[nb-1]` | **FUNCTIONAL** |
| empty characterisation | **FUNCTIONAL** |
| `size_ == \old(size_) - 1` | **PROVED** (normal form) |
| returned value minimum / occurred / one occurrence removed | **NOT SPECIFIED** |

`drainBottom` proves the *count* bookkeeping and leaves the *structure* and *content*. Its loop
invariant duplicates the class invariant plus the chain, and the `partition` call is in the loop
body — that is where the 164 goals come from.

---

## 9. `partition(int[] b, int len, int pidx, int[] moved)` — open, 471 goals

| Clause | Status | Goal mentions |
|---|---|---:|
| `1 <= \result && \result <= len` | **FUNCTIONAL** | 14 028 |
| kept side `b[j] >= \old(b[pidx])` | **FUNCTIONAL** | 15 640 |
| moved side `moved[j] <= \old(b[pidx])` | **FUNCTIONAL** | 13 884 |
| multiset conservation `kept ⊕ moved == \old(b)` | **FUNCTIONAL** | 13 884 |
| progress `\old(b[j]) < p ==> \result < len` | **FUNCTIONAL** | 17 300 |

Plus the precondition (5 035 mentions), the scan loop invariants (5 148), and the `assignable`
block (487). All five postcondition clauses are in the residual; none is proved.

Two notes:

- The progress clause was written `(\forall int j; 0 <= j && j < len; \old(b[j]) < p ==>
  \result < len)`. Because `1 < len` the domain is non-empty, so this was *logically* the intended
  `(\exists j …) ==> …`, but it reads as a typo. On 2026-12-16 it was rewritten with the explicit
  existential: `(\exists int j; 0 <= j && j < len; \old(b[j]) < \old(b[pidx])) ==> \result < len`
  (see docs/jml-specification.md §7).
- The multiset conservation needs the array-level kept/moved split, which `splitCountAt` does not
  provide (that lemma is about the heap's buckets, not this array). A dedicated
  `partition` prefix/suffix split is the missing lemma here.

---

## 10. Class invariant — per conjunct

`//@ public invariant` in `QuickHeap.java` (lines 45–63).

| Conjunct | Closed rows | Open mutation rows |
|---|---|---|
| 5 arrays non-null | **PROVED** | normal-form hypothesis (5 disjuncts per goal) |
| 10 pairwise array inequalities | **PROVED** | normal-form hypothesis (10 disjuncts per goal) |
| `0 <= np && nb == np + 1` | **PROVED** | **PROVED** / bookkeeping |
| `bucketStart.length == bucketCap.length == lens.length` | **PROVED** | **FUNCTIONAL** (grow) |
| `bucketStart.length >= nb && pivots.length >= np` | **PROVED** | **FUNCTIONAL** (grow) |
| per-bucket `0 <= bucketStart[b]`, `0 < bucketCap[b]`, `0 <= lens[b] <= bucketCap[b]`, inside arena | **PROVED** | **FUNCTIONAL** (append/grow/drain) |
| region separation | **PROVED** | **FUNCTIONAL** (grow/drain) |
| `pivots` non-increasing | **PROVED** | **FUNCTIONAL** (drain) |
| `size_ == (\sum b < nb; lens[b])` | **PROVED** | **FUNCTIONAL** (append/push/drain); one-step form closed by `splitSizeAt` |
| non-bottom liveness `1 <= lens[b]` | **PROVED** | **FUNCTIONAL** (drain) |
| bottom liveness `0 < size_ ==> 1 <= lens[nb-1]` | **PROVED** | **FUNCTIONAL** (drain) |
| empty characterisation | **PROVED** | **FUNCTIONAL** (drain) |
| element/pivot chain | **NOT SPECIFIED** | **NOT SPECIFIED** |

**Why the chain is not a class invariant.** KeY's class-invariant well-definedness obligation
cannot discharge the array-index WD of the nested read
`pivots[b] <= bucketData[bucketStart[b]+j] <= pivots[b-1]`: the WD goal does not assume sibling
invariant conjuncts and `created` does not imply non-null. Adding it blocks *every* contract
proof, including `size`/`isEmpty`. The chain is therefore stated only in `drainBottom`'s
`requires`/`ensures`. This is an engine limitation with a specification workaround — **not** a
proof of the chain, and it leaves the chain unproved for `push`/`appendToBucket`.

The `0 < bucketCap[b]` conjunct is a correctness fix: the earlier `0 <=` admitted a
zero-capacity bucket for which `growBucketArray`'s precondition fails.

---

## 11. Summary of the honest position

- **Proved:** both constructors, `size`, `isEmpty`, `growPivotCapacity`, `growBucketCapacity`,
  `randomIndex` (relative to the arithmetic taclet layer), `splitSizeAt`, `splitCountAt`.
- **Open, normal-form only:** `classify` (4), `pop` (2). Verified by parsing: those goals are
  10 alias + 5 null + `self = null` and nothing else.
- **Open with functional residuals:** `appendToBucket` (22; content triple), `push` (96; **one**
  clause, replicated across ~85 branches), `growBucketArray` (16; all 7 clauses + 4 invariants),
  `drainBottom` (164; structural block), `partition` (471; all 5 clauses + scan invariants).
- **Specification gaps that block a "heap is correct" claim regardless of the gate:**
  1. the element/pivot chain is not a class invariant (engine WD limitation) and is not a
     postcondition of `push`/`appendToBucket`;
  2. `pop` and `drainBottom` never state that the returned value is a minimum, occurred, or was
     removed exactly once.
- **Corrections to earlier notes in this repository:**
  - `growBucketArray` is applied **modularly**, not inlined; there are no fresh-array alias
    goals in the append residual.
  - the `assignable` frame of `appendToBucket`/`push` is **adequate**; adding
    `bucketStart[*]`/`bucketCap[*]` is measured worse (22 → 29, 96 → 98);
  - putting the size-split tautology in the class invariant removes the lemma-call heap names and
    collapses the counts (`appendToBucket` 22 → 10, `push` 96 → 10, `partition` 471 → 17,
    `drainBottom` 164 → 6) but breaks `growBucketCapacity`, `growPivotCapacity` and worsens
    `classify`/`pop`, so it is **not** adopted. See §14.

---

## 12. Reproducing the residuals

```bash
# one row, open goals printed and a proof tree saved
java -Xmx3g -jar verify/tools/key-cli/key-cli.jar prove \
  --choose-contract 'edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::appendToBucket(int,int)].JML normal_behavior operation contract.0' \
  --timeout 120000 --print-open-goals=5 \
  --proof /tmp/append.proof --save-partial verify/project.key

# whole gate
KEY_MAX_STEPS=150000 KEY_GUARD_S=120 bash verify/verify.sh

# clause-level attribution of a saved proof (this document's tables)
python3 /home/tmp/opencode/classify_goals.py /tmp/append.proof
```

The classifier parses `(opengoal …)` entries, splits each succedent at parenthesis depth 0,
recognises the 10 distinctness and 5 null equalities, and prints KeY's `ensures/requires/
invariant/assignable @ line N` origins per goal.

---

## 13. What the measurements suggest as next steps

Ordered by expected value, derived from the attribution above rather than from the goal count.
**Read §14 first**: the placement experiments there supersede items 1–2 — the goal counts collapse
when the split lives in the class invariant, and the only thing preventing adoption is engine
support for `\sum` congruence over replaced arrays and for anonymous-heap identification.
1. **`push` is a branch problem, not a specification problem.** One clause, ~10 distinct shapes,
   one replicated 84 times. Tested lever: `mergeGenerateIsWeakeningGoal:on` — measured and
   rejected, `push` 96 → 95 while `appendToBucket` got worse, 22 → 26. Remaining levers: inline
   `classify`, or give `push` its own bucket-level split so the multiset obligation is stated once
   instead of being re-derived per branch.
2. **`appendToBucket` needs the content triple, not more lemmas.** The two split lemmas close the
   one-step `size`/count forms; what remains is prefix, other-`lens` and their interaction with
   `bsum`, i.e. the `b2 != b` sum regions. A one-step split over `b2 != b` (not over `b`) is the
   missing shape.
3. **`growBucketArray` would be the right functional target** if a *closed* element-moving row is
   wanted: 16 goals, 5 distinct shapes, and closing it would remove the modular-grow hypothesis
   that `appendToBucket` and `push` depend on. Caveat from §7: 201 of its disjuncts are
   array-identity side conditions, and asserting them explicitly is measured worse (16 → 17), so
   this row needs engine support for post-allocation array identity before it can close.
4. **`partition` needs its own kept/moved split lemma**; `splitCountAt` does not apply.
5. **`pop`/`drainBottom` need specification work first** (minimum, occurrence, one-per-pop) before
   any closure claim means anything.

---

## 14. Placement experiments for the size split (all measured 2026-12-14)

The one-step `bsum` size split is a **tautology** for `0 <= b < nb`. It therefore has more than
one possible home, and the four homes were measured against the base configuration
(`splitSizeAt`/`splitCountAt` method calls, 9 closed / 7 open).

| Placement | `appendToBucket` | `push` | Closed rows |
|---|---:|---:|---|
| **base:** `splitSizeAt(b)` method call (`assignable \nothing`) | **22** | **96** | **9** |
| tautology as **class-invariant** conjunct, call removed | **10** | **10** | **6** ← regressions |
| tautology in `appendToBucket`'s **`requires`**, call removed | 26 | 99 | 9 |
| `//@ assert` of the tautology at the **end** of the method body | 26 | — | — |
| `//@ assert` of the tautology at the **start** of the method body | 30 | 95 | — |
| extra `splitBucketAppend` last-element lemma at the call site | 25 | — | — |

With the tautology in the class invariant the goal counts collapse across the board —
`push` 96 → 10, `partition` 471 → 17, `drainBottom` 164 → 6 — but **three previously closed rows
break**, so the configuration cannot be adopted:

| Row | Base | Invariant placement |
|---|---:|---:|
| `growBucketCapacity` | **closed** | open, 11 goals |
| `growPivotCapacity` | **closed** | open, 9 goals |
| `classify` | open, 4 | open, 17 |
| `pop` | open, 2 | open, 9 |

Two distinct engine gaps cause the regressions, which is why no placement wins:

1. **`\sum` does not transfer across pointwise-equal array replacement.** `growBucketCapacity`
   and `growPivotCapacity` install fresh arrays (`lens = nl`, `pivots = np`) with an `ensures`
   stating pointwise equality for `i < nb`, but the invariant tautology is a `\sum` over the new
   array term and KeY has no congruence step from "pointwise equal" to "equal `bsum`".
2. **Anonymous heaps are never identified with their source.** For `assignable \nothing`
   methods the call rule introduces `anon(pre, empty, f) = post` but never
   `anon(h, empty, f) = h`, so any invariant conjunct that reads the heap through `\sum` becomes
   unprovable for `classify`, `pop` (and for the lemma calls in `appendToBucket`/`push`, see §5).
   A bare engine axiom `anon(h, empty, h2) = h` is **not sound** under KeY's own `selectOfAnon`
   rule, which takes values at `freshLocs(h)` from `h2` regardless of the assignable set — so this
   gap cannot be closed by a one-line taclet.

Consequence: the **class-invariant** placement is the right *specification* shape (it is the only
form that removes the lemma-call heap names), and it is blocked on engine support, not on JML
wording. Any further attempt should first establish gap 1 and gap 2 as admissible rules, rather
than adding more lemmas.

### Budget is not the limit (measured)

`appendToBucket` with a 600 s budget and 6 GB heap stops **by itself at 169 s** with status
`open` (29 goals) — the prover saturates, it is not starved. Raising `KEY_GUARD_S` will not close
these rows; the two gaps above will.

### Levers that were tested and rejected

| Lever | Result |
|---|---|
| `mergeGenerateIsWeakeningGoal:on` | `push` 96 → 95, `appendToBucket` 22 → **26** |
| adding `bucketStart[*]`, `bucketCap[*]` to the frame | `appendToBucket` 22 → **29**, `push` 96 → **98** |
| 600 s budget instead of 120 s | same residual (saturates at 169 s) |
| removing the prefix-preservation clause | 22 → **27** |
| extra bucket-internal last-element split lemma | 22 → **25** |
| `//@ assert` of fresh-array distinctness after allocation (`growBucketArray`) | 16 → **17** |

The last row matters for the plan: this is why `growBucketArray` cannot be closed by a one-line
specification change — KeY does not discharge the array-identity side conditions it generates
after `bucketData = newData; bucketStart = newStart; bucketCap = newCap`.
