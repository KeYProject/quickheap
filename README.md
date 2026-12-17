# QuickHeap: a min-order QuickHeap over `int` keys, verified with KeY

This repository holds two QuickHeap priority queues over primitive `int` keys, annotated with
**JML** and checked with the **KeY** theorem prover:

| Class | Layout | Verification |
|-------|--------|--------------|
| [`ClassicQuickHeap`](src/main/java/edu/kit/quickheap/ClassicQuickHeap.java) | original Navarro &amp; Paredes layout (*Algorithmica* 57:585–620, 2010): one array, a stack of pivot positions, in-place swaps | **fully verified: 24 of 24 contracts closed**, including the functional contracts of `push` and `pop` |
| [`QuickHeap`](src/main/java/edu/kit/quickheap/QuickHeap.java) | *scalar SimdQuickHeap* layout (Breitling / Groot Koerkamp / Williams, ESA 2026, arXiv:2604.25681): flat bucket arena | partial: 11 of 17 gate rows closed; no element-moving contract is closed |

**`ClassicQuickHeap` is the verified implementation.** Its abstract state is a ghost sequence
`elems` of the stored keys:
- `push(x)` ensures `\dl_seqPerm(elems, \old(elems) ++ [x])`.
- `pop()` ensures `\dl_seqPerm(\old(elems), [\result] ++ elems)` and that `\result` is `<=`
  every remaining element. In words: it removes exactly one occurrence of a minimum.
- `pop()` on an empty heap throws `IllegalArgumentException` and changes nothing.

Every proof uses **Java's real integer semantics** (`intRules:javaSemantics`: 32- and 64-bit
two's-complement wrap-around), so the contracts hold for the code as the JVM runs it, overflow
included. Every proof closes with KeY's standard rule base: **no user-supplied taclets**, axioms,
or `assume` statements. The former arithmetic "trust layer" was unsound and was removed on
2026-12-16 (see below). The gate is honest: a proof counts only when KeY's `Proof.closed()` reports it
closed, machine-readably as `KEY_RESULT status: "closed"`. The specification and the proof
techniques are explained in
[`docs/classic-quickheap-verification.md`](docs/classic-quickheap-verification.md).

The code is written for Java 11 and uses only primitives and plain arrays (no generics, lambdas, or
library collections).

## Data structure

Both classes offer:

* `push(int x)`: insert a key.
* `pop()`: remove and return a *global minimum* (requires `0 < size()`).
* `size()` / `isEmpty()`: element count queries.

**`ClassicQuickHeap`.** The live elements are `a[first..last)`. A stack `s[0..ns)` records the
positions of earlier pivots, which strictly decrease along the stack. Every pivot separates the
live elements: everything to its left is `<=` it, everything to its right `>=` it.
- `pop` partitions the bottom segment around a random (seeded-LCG) element until a pivot sits at
  `first`, then removes it.
- `push` appends the key and moves it left past every larger pivot. Each of those pivots moves one
  cell to the right.

**`QuickHeap`.** All elements live in a single flat `int[]` arena. `bucketStart[]`, `bucketCap[]`,
and `lens[]` split it into `nb = np + 1` buckets, separated by a non-increasing pivot array
`pivots[]`. `pop` splits the bottom bucket around a random pivot until it holds one element. See
[`docs/superpowers/specs/2026-11-11-quickheap-design.md`](docs/superpowers/specs/2026-11-11-quickheap-design.md).

## Requirements

* JDK 21 (Gradle toolchain; the verified code compiles at `--release 11`)
* Gradle 8.10 (via the wrapper, `./gradlew`)
* For verification only: `verify/tools/key-cli/key-cli.jar` — the KeY headless CLI
  ([`docs/keY-interface-requirements.md`](docs/keY-interface-requirements.md)), bundling KeY
  3.1.0-dev. It is committed in-repo, so verification has zero downloads. The jar is an opaque
  binary whose source/build is not in this repository; its SHA-256 and trust implications are
  recorded in [`verify/README.md`](verify/README.md#provenance-and-trust-key-cli).

## Build & test

```bash
./gradlew test            # 94 JUnit 6 tests (differential vs PriorityQueue, determinism, structure, stress, branch coverage)
./gradlew check           # tests + JaCoCo 100% branch-coverage gate
./gradlew classes         # compile the verified sources
```

The build uses **JUnit 6.1.3** and **JaCoCo 0.8.12**. `./gradlew check` enforces 100% branch
coverage of the production code (no exclusions, threshold `COVEREDRATIO = 1.0` for `BRANCH`).

CI (`.gitlab-ci.yml`) runs three jobs:
- `test`: `./gradlew check`, **blocking**.
- `verify-classic`: the KeY gate over the `classic-*` rows, **blocking** (all closed).
- `verify`: the full gate, including the open `QuickHeap` rows, **non-blocking**.

## Verification

The gate is `verify/verify.sh`: it proves every theorem in
[`verify/contracts.list`](verify/contracts.list) from scratch with `key-cli` and fails unless all
are `Proof.closed()` (machine-reported as `KEY_RESULT` `status: "closed"`). Settings ride in the
load file [`verify/project.key`](verify/project.key).

```bash
bash verify/verify.sh                       # full matrix, 150k steps / 300 s per row (defaults)
grep -E '^#|ClassicQuickHeap' verify/contracts.list > /tmp/classic.list
KEY_LIST=/tmp/classic.list bash verify/verify.sh   # ClassicQuickHeap rows only: exits 0
```

Rows run in parallel (`KEY_JOBS`, default `nproc`). The full matrix exits non-zero because the
`QuickHeap` rows are still open (35 of 41 rows closed: all 24 `classic-*` rows plus 11 of 17
`QuickHeap` rows). Only its `KEY_RESULT` lines and exit status are authoritative;
timings and residual goal counts quoted in prose are samples and vary by machine, engine build,
step budget, and timeout.

* [`verify/README.md`](verify/README.md) — CLI reference, settings findings, per-contract evidence,
  key-cli provenance/trust note, and recorded KeY limitations.
* [`docs/classic-quickheap-verification.md`](docs/classic-quickheap-verification.md): the
  `ClassicQuickHeap` specification, proof decomposition, and the techniques that made it close.
* [`docs/jml-specification.md`](docs/jml-specification.md) — report explaining the `QuickHeap` JML
  specification (class invariant conjunct by conjunct, every method contract, loop invariants,
  frames, and the remaining obligation families).
* [`docs/verification/unproven-clauses.md`](docs/verification/unproven-clauses.md) — per-method
  audit of what is **not** machine-proved: separates normal-form branch hypotheses from genuinely
  unproven functional clauses, and lists the clauses the contracts do not state at all.
* [`docs/keY-interface-requirements.md`](docs/keY-interface-requirements.md) — the KeY headless
  interface spec `key-cli` implements.
* [`verify/goalviewer/GoalViewer.java`](verify/goalviewer/GoalViewer.java) / `verify/smtprobe`
  — open-goal classification and Z3-verdict diagnostics.
* `verify/scripts/<theorem>.pscript` — optional per-theorem tactic scripts (none currently).

### Sound gate (2026-12-16)

The former trust layer in `verify/project.key` (user taclets for `jmod`/`jdiv` ranges and an
unsigned-shift fact) contained two **false** rules: `jmod_ge_zero` (`m >= 1 -> 0 <= jmod(x,m)`;
KeY's `jmod` is Java `%`, negative for a negative dividend) and `unsigned_shift_non_negative`
(false for shift distance 0). With them loaded, KeY closed the false contract
`requires -3 < x && x < 0; ensures x % 3 >= 0`. Every proof produced with that load file was
therefore untrustworthy. Changes:

* the `\rules` block is gone; every row is proved with KeY's own rule base only;
* `NON_LIN_ARITH_DEF_OPS` replaces `NON_LIN_ARITH_NONE` (KeY's own `/`, `%` reasoning);
* `randomIndex` returns `Math.floorMod(r, len)` (identical at run time since `r >= 0`); its range
  follows from the JavaRedux contract of `floorMod`;
* pivot sortedness is stated **pairwise** (`\forall i <= j < np; pivots[i] >= pivots[j]`)
  instead of only for neighbours; the neighbour form needs induction, which is why `classify`
  was open (its residual was a genuine functional goal, not a null side condition);
* read-only loops and the split lemmas use `assignable \strictly_nothing`, so a call does not
  anonymise the heap;
* `verify/contracts.list` may carry a third column of per-row **strategy** overrides
  (`KEY=VALUE,...`, only `*_OPTIONS_KEY*` keys; taclet options are never overridable), and
  `verify.sh` runs rows in parallel (`KEY_JOBS`, default `nproc`).

### Java integer semantics (2026-12-17)

`verify/project.key` uses `intRules:javaSemantics` instead of `arithmeticSemanticsIgnoringOF`.
Under the old setting `int` behaved like a mathematical integer, so a proof said nothing about
overflow. Now every arithmetic operation wraps as in Java. Under this setting:

* **`ClassicQuickHeap` keeps all its rows.** Two adjustments were needed:
  - The sift loop computes `k1 = k + 1` once and passes it to `siftStep`. The step's
    postcondition `siftInv(k1, ...)` is then the same atom as the next loop invariant; Java's
    wrapping `k + 1` would otherwise not match the contract's mathematical `k + 1`.
  - Three rows needed a different strategy setting: `contentsAsSeq` and `removeMin` (WP), and
    `pushPivot` (DEL+WP).

  The `push` precondition `elems.length < Integer.MAX_VALUE / 4` is what keeps `grow`'s
  `2 * n + 16` from wrapping.
* **`QuickHeap` first dropped from 10 to 7 rows, then recovered all of them.**
  - `classify` closes again with DEL+WP.
  - `growPivotCapacity` and `growBucketCapacity` were genuinely wrong under Java semantics:
    `2 * length` wraps negative beyond 2³⁰, and `new int[n]` then throws. They now require
    `length <= Integer.MAX_VALUE / 2`.
  - `randomIndex` is now a `helper`: its only caller, `drainBottom`, is a helper too, and its
    proof no longer re-proves the `\sum`-based invariant through 2⁶⁴-modular arithmetic.
  - A new `accessible \inv` clause (row `inv-accessible`, proved) lists the fields the
    invariant reads; `state` is not among them.
* **`arithmeticSemanticsCheckingOF` was rejected.** It adds a no-overflow obligation to every
  operation, but the pivot generator in `randomIndex` *relies* on `long` wrap-around
  (`state * RNG_MULT + RNG_ADD`), so that obligation is false by design.

### Verification status (authoritative, 2026-12-17)

This table is the **status of record**. [`verify/README.md`](verify/README.md) has the supporting
evidence. Every contract is proved fresh through KeY's `Proof.closed()` gate with the in-repo
`key-cli` (KeY 3.1.0-dev; `KEY_MAX_STEPS=150000`, `KEY_GUARD_S=300` per row), with
`intRules:javaSemantics`. Rows are proven by canonical contract name, as listed in
[`verify/contracts.list`](verify/contracts.list). **The full gate closes 35 of 41 rows: all 24
`ClassicQuickHeap` rows and 11 of 17 `QuickHeap` rows.**

#### `ClassicQuickHeap`: 24 / 24 closed

| Contract | Status | Notes |
|----------|--------|-------|
| `ClassicQuickHeap()`, `ClassicQuickHeap(long)` | ✅ closed | `elems == \seq_empty` |
| `size()`, `isEmpty()` | ✅ closed | in terms of `elems.length` |
| `push(int)` | ✅ closed | `\dl_seqPerm(elems, \old(elems) ++ [x])` |
| `pop()` | ✅ closed | `\dl_seqPerm(\old(elems), [\result] ++ elems)`; `\result` `<=` every remaining element |
| `pop()` on an empty heap | ✅ closed | `exceptional_behavior`: `signals_only IllegalArgumentException`, `elems` unchanged |
| `sift(int)`, `siftStep(int,int,int,int)` | ✅ closed | push loop and loop body (`helper`) |
| `removeMin()` | ✅ closed | removes the pivot at `first` |
| `partition(int,int)`, `lomuto(int)` | ✅ closed | in-place Lomuto partition; loop in a `helper` |
| `pushPivot(int)`, `grow()`, `swap(int,int)`, `randomIndex(int)` | ✅ closed | |
| lemmas `pivotFacts`, `contentsAsSeq`, `orderAt`, `pivotsDistinct`, `siftDone` | ✅ closed | empty bodies, `\strictly_nothing` |
| model predicates `coupled()`, `siftInv(...)` | ✅ closed | well-definedness |
| `accessible \inv` | ✅ closed | dependency contract of the invariant |

What the `ClassicQuickHeap` proofs do **not** cover:

* **Running time.** The expected `O(log n)` amortised cost is not stated; KeY proves functional
  correctness and termination (every loop has a `decreases` clause), not complexity.
* **Trust base.** KeY 3.1.0-dev, the opaque `key-cli.jar`, and the JavaRedux library contract of
  `Math.floorMod`. Details are in
  [`docs/classic-quickheap-verification.md`](docs/classic-quickheap-verification.md) §7.

#### `QuickHeap` (SimdQuickHeap layout): 11 / 17 closed

A 2026-12-14 static-core verification spike for this layout was a **no-go**; see
[`docs/superpowers/specs/2026-12-14-static-core-spike-result.md`](docs/superpowers/specs/2026-12-14-static-core-spike-result.md).
The sound-gate changes of 2026-12-16 brought it to 8/14 heap contracts (10/16 rows) under
overflow-ignoring arithmetic. Work then moved to `ClassicQuickHeap`. Since 2026-12-17 the gate
uses Java's real integer semantics; all 10 rows close again (see the section on Java integer
semantics above), and the new `accessible \inv` row makes 11.

| Contract | Status |
|----------|--------|
| `QuickHeap(long)` (seeded constructor) | ✅ closed |
| `QuickHeap()` (default constructor) | ✅ closed |
| `size()` | ✅ closed |
| `isEmpty()` | ✅ closed |
| `growPivotCapacity()` | ✅ closed (requires `pivots.length <= Integer.MAX_VALUE / 2`) |
| `growBucketCapacity()` | ✅ closed (requires `bucketStart.length <= Integer.MAX_VALUE / 2`) |
| `randomIndex(int)` | ✅ closed (`helper`; `Math.floorMod` library contract) |
| `accessible \inv` | ✅ closed (dependency contract; `state` excluded) |
| `classify(int)` | ✅ closed (pairwise pivot sortedness) |
| `splitSizeAt(int)` (verification lemma) | ✅ closed (one-step `bsum` size split; used by `appendToBucket`) |
| `splitCountAt(int)` (verification lemma) | ✅ closed (one-step `bsum` multiset-count split; used by `appendToBucket`) |
| `push(int)` | ❌ open |
| `appendToBucket(int,int)` | ❌ open |
| `partition(int[],int,int,int[])` | ❌ open |
| `growBucketArray(int)` | ❌ open |
| `drainBottom()` | ❌ open |
| `pop()` | ❌ open (contract states only `size_ == \old(size_) - 1`) |

Interpretation (`QuickHeap`):

* **No element-moving contract is closed.** `push`, `appendToBucket`, `partition`,
  `growBucketArray`, `drainBottom`, and `pop` all leave proof goals open, so the heap's
  functional behaviour (minimum returned, multiset shift) is **not** KeY-verified.
* `pop()`'s contract at
  [`QuickHeap.java`](src/main/java/edu/kit/quickheap/QuickHeap.java) states only the size
  decrease. It says nothing about the returned value or about element preservation, and its proof
  is open. The `drainBottom()` helper carries a richer contract, but that proof is open too.
* `pop` leaves an **open goal** whose succedent is a null disjunction
  (`bucketStart = null ∨ … ∨ self = null`) while the antecedent carries `created(...) = TRUE` /
  `wellFormed(heap)` facts. Reading that as "the branch assumes the fields are non-null, so this is
  only a null-safety side condition" is a **diagnostic interpretation** (the GoalViewer heuristic
  plus a normal-form argument), not a proof: the cited non-null hypotheses are not visibly in the
  antecedent. The Lean file `verify/lean/QuickHeapResiduals.lean` proves a tautology under
  *assumed* non-nullness and does not close the actual residual. This row therefore remains
  **open**; this note does not claim these goals are functional bugs. The other open rows
  additionally leave `\sum`/array-content obligations. See [`verify/README.md`](verify/README.md)
  for per-contract evidence; residual counts are sample/engine-dependent.
* Every row leaves a proof file under `verify/proofs/` — the closed proof, or a partial proof for
  an open row (`--save-partial`). The directory is git-ignored; files can be re-checked with
  `key-cli replay`, but the gate never trusts a stored proof.

#### `QuickHeap` re-specification (in progress, not yet in the gate)

The table above is the committed state. A re-specification modelled on `ClassicQuickHeap` is
being worked out on a separate copy and is **not committed yet**; none of its results below count
until they pass the gate.

* **Ghost view.** A ghost sequence `elems` lists the keys bucket by bucket, and a ghost
  sequence `off` gives each bucket's start in `elems`. The invariant is four model
  predicates: `shape()` (arena layout, pairwise region separation, pivot order), `offs()` (offsets),
  `coupled()` (arena ↔ `elems`) and `ranged()` (every key lies between its bucket's pivots).
  `ranged()` is the element/pivot chain that the committed invariant had to leave out.
* **`push` gets a full contract:** `\dl_seqPerm(elems, \seq_concat(\old(elems), \seq_singleton(x)))`.
  It closes on the work copy, and so do `appendToBucket`, the store and length-bump steps
  (`appendStep`, `storeAt`, `bump`) and the permutation and offset lemmas.
* **Still open on the work copy:**
  * one bucket-slice lemma (`bucketFacts`) and `growBucketArray` on the `push` path;
  * `pop`, `drainBottom` and `partition`, which still have to be moved to the new invariant.
* **What made the difference:**
  * per-row `NON_LIN_ARITH_NONE`, which turns off nonlinear arithmetic;
  * small `helper` steps whose contracts state exactly the predicates the next step needs;
  * "free slot" facts stated as one-variable formulas without guards, so that KeY's
    quantifier instantiation finds them.

JML frames are exact in both classes (no `assignable \everything`). For example,
`ClassicQuickHeap.push` = `a, a[*], first, last, s, s[*], elems`, and `QuickHeap.push` =
`size_, lens[*], bucketData, bucketData[*], bucketStart, bucketCap`.

## Layout notes / verification constraints (`QuickHeap`)

Two design decisions shape the code so KeY can prove it; both are documented in
[`verify/README.md`](verify/README.md) and the design spec:

* **Flat bucket arena.** All bucket elements live in one flat `int[]`; buckets are tracked by
  `bucketStart[]` / `bucketCap[]` / `lens[]`. Storing element values (plain `int`s) keeps the array
  bookkeeping simple for the prover — the earlier per-bucket `int[][]` layout could not be handled.
* **Bookkeeping-only class invariant.** The public invariant covers memory safety and layout
  (bounds, region separation, size bookkeeping). The element/pivot ordering chain is specified in
  the operation contracts (`drainBottom` carries it in full), because KeY cannot discharge the
  obligations raised by reading bucket contents directly in the invariant.

## Project layout

```
src/main/java/edu/kit/quickheap/ClassicQuickHeap.java  # fully verified implementation + JML specs
src/main/java/edu/kit/quickheap/QuickHeap.java         # SimdQuickHeap layout, partially verified
src/test/java/edu/kit/quickheap/                       # JUnit 6 tests (94; 100% branch coverage)
verify/                                         # KeY gate: verify.sh, contracts.list, project.key,
                                                #   proofs/, tools/key-cli (committed jar), goalviewer,
                                                #   smtprobe; Makefile wraps verify.sh; sweep.sh and
                                                #   quickheap.key are legacy/historical
docs/                                           # ClassicQuickHeap report, QuickHeap JML report,
                                                #   design spec, KeY interface notes, task plan
```
