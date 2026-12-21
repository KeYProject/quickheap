# QuickHeap: a min-order QuickHeap over `int` keys, verified with KeY

This repository holds two QuickHeap priority queues over primitive `int` keys, annotated with
**JML** and checked with the **KeY** theorem prover:

| Class | Layout | Verification |
|-------|--------|--------------|
| [`ClassicQuickHeap`](src/main/java/edu/kit/quickheap/ClassicQuickHeap.java) | original Navarro &amp; Paredes layout (*Algorithmica* 57:585–620, 2010): one array, a stack of pivot positions, in-place swaps | **fully verified: 24 of 24 contracts closed**, including the functional contracts of `push` and `pop` |
| [`QuickHeap`](src/main/java/edu/kit/quickheap/QuickHeap.java) | *scalar SimdQuickHeap* layout (Breitling / Groot Koerkamp / Williams, ESA 2026, arXiv:2604.25681): flat bucket arena | **fully verified: 208 of 208 contracts closed**, including the functional contracts of `push` and `pop` |

**Both implementations are fully verified** (since 2026-12-20). Each has the same abstract
state, a ghost sequence `elems` of the stored keys, and the same functional contracts:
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
[`docs/classic-quickheap-verification.md`](docs/classic-quickheap-verification.md) (for
`ClassicQuickHeap`) and in the status section below (for `QuickHeap`); every gate row with its
proof statistics is listed in
[`docs/verification/contract-overview.md`](docs/verification/contract-overview.md).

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

CI runs on GitHub Actions on every push to `main` and on every pull request:
- [`test`](.github/workflows/test.yml): `./gradlew check` (tests and the 100% branch-coverage
  gate).
- [`verify`](.github/workflows/verify.yml): the full KeY proof gate. Its 232 rows (about 4 hours
  of compute) are split into 12 parallel jobs, balanced by each row's runtime in the last gate run
  (`verify/shard.py`, `verify/row-times.tsv`). Each job proves its rows one at a time, with the SMT
  solvers set up by [`KeYProject/setup-smt`](https://github.com/KeYProject/setup-smt) and per-row
  heaps capped at 12 GB (`KEY_XMX_MAX`) to fit the 16 GB runners. The final `gate` job fails
  unless every row closed, and uploads the combined `contract-overview.md`.

## Verification

The gate is `verify/verify.sh`: it proves every theorem in
[`verify/contracts.list`](verify/contracts.list) from scratch with `key-cli` and fails unless all
are `Proof.closed()` (machine-reported as `KEY_RESULT` `status: "closed"`). Settings ride in the
load file [`verify/project.key`](verify/project.key).

```bash
bash verify/verify.sh                       # full matrix, 150k steps / 300 s per row (defaults)
KEY_GUARD_S=1800 KEY_XMX=6g bash verify/verify.sh # full matrix with the limits of the last full run
grep -E '^#|ClassicQuickHeap' verify/contracts.list > /tmp/classic.list
KEY_LIST=/tmp/classic.list bash verify/verify.sh   # ClassicQuickHeap rows only
python3 verify/shard.py 3 12 /tmp/s.list           # shard 3 of 12, as one CI job proves it
KEY_LIST=/tmp/s.list KEY_JOBS=1 KEY_GUARD_S=3600 KEY_XMX=6g KEY_XMX_MAX=12g bash verify/verify.sh
```

Rows run in parallel (`KEY_JOBS`, default `nproc`). Each KeY run gets its own `java.io.tmpdir`
(KeY leaves large `java_translations*.txt` dumps there) and a heap of `KEY_XMX` (default `3g`).

**Deterministic proof search.** With the JVM's default settings, KeY's automatic proof search is
not deterministic from run to run: the same contract, settings and jar closed in one JVM and
stopped with open goals in the next (the seeded `QuickHeap` constructor closed in about 3 runs
out of 4, `bump` in about 1 out of 4). The variation comes from the iteration order of
identity-hashed collections inside KeY, which depends on the identity hashes the JVM assigns:
* turning off KeY's parallel prover changed nothing;
* with a constant identity hash (`-XX:+UnlockExperimentalVMOptions -XX:hashCode=2`), every
  repeated run of a row took the same path and gave the same result.

`verify.sh` does not pass these options by default: they make KeY slower, by about 1.3× to 4× on
the large rows, because every identity-hashed map degrades to one collision list. To get
reproducible runs, set them through `KEY_JAVA_OPTS`. Proofs that run into the time limit can also
depend on machine load. For that case, a row that ends open or timed out is retried up to
`KEY_RETRIES` more times (default 2). Only a run that closes the proof counts, so retrying never
weakens what is proved; the report marks rows that needed a retry.

Every row of the full matrix closes (232 of 232: 24 `ClassicQuickHeap` rows and 208 `QuickHeap`
rows). A row may raise its own step budget (`MAX_STEPS=<n>`) and heap (`XMX=<size>`) in column 3
of `contracts.list`; both are search limits and change nothing in the logic. The longest row,
`splitWrite`, takes about 20 minutes. Only the gate's `KEY_RESULT` lines and exit status are authoritative;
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

### Verification status (authoritative, 2026-12-20)

This table is the **status of record**. [`verify/README.md`](verify/README.md) has the supporting
evidence; its `QuickHeap` details predate the 2026-12-18 re-specification.
[`docs/verification/contract-overview.md`](docs/verification/contract-overview.md) lists every
row with its proof statistics (runtime, proof nodes, branches, contract and loop-invariant
applications, settings); regenerate it with `python3 verify/overview.py` after a gate run. Every contract is
proved fresh through KeY's `Proof.closed()` gate with the in-repo `key-cli` (KeY 3.1.0-dev;
`KEY_MAX_STEPS=150000`), with `intRules:javaSemantics`. Rows are proven by canonical contract
name, as listed in [`verify/contracts.list`](verify/contracts.list). **The last complete gate run
(2026-12-20, deterministic search, `KEY_GUARD_S=1800`, `KEY_XMX=6g`, 64 rows in parallel) closed
all 232 rows: 24 `ClassicQuickHeap` rows and 208 `QuickHeap` rows.** In that run `splitBelow`
stayed open under the setting the sweep had chosen (NL+DEL); with DEL+WP it closes in 34 s
(confirmed in two runs), and `contracts.list` now uses that setting. Every other row closed on
its first attempt. Summed over all rows the proofs take about 4 hours of wall time and 2.5
million proof nodes.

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

#### `QuickHeap` (SimdQuickHeap layout): 208 / 208 closed

`QuickHeap` was re-specified on 2026-12-18 along the lines of `ClassicQuickHeap`. The numbers
are from the full gate run of 2026-12-20 described above.

* **Ghost view.** A ghost sequence `elems` lists the keys bucket by bucket, and a ghost sequence
  `off` gives each bucket's start in `elems`. The invariant is five model predicates:
  * `shape()`: arena layout, pairwise region separation, pivot order;
  * `offs()`: the offsets;
  * `coupled()`: arena ↔ `elems`, stated with and without the `(\bigint)` cast;
  * `ranged()`: every key lies between its bucket's pivots;
  * `floors()`: pivot `c` bounds every key of buckets `0..c` from below.

  `ranged()` and `floors()` are the element/pivot chain that the earlier invariant had to leave
  out.
* **Contracts.**
  * `push(x)` ensures `\dl_seqPerm(elems, \old(elems) ++ [x])`.
  * `pop()` ensures `\dl_seqPerm(\old(elems), [\result] ++ elems)` and that `\result` is `<=`
    every remaining key.
  * `pop()` on an empty heap throws `IllegalArgumentException` and changes nothing.

| Group | Status |
|-------|--------|
| constructors, `size`, `isEmpty`, `classify`, `randomIndex`, `growPivotCapacity`, `growBucketCapacity` | ✅ closed |
| `push` and every step under it: `appendToBucket`, `slotFree`, `storeAt`, `bucketFacts`, `appendStep`, `bump`, the permutation and offset lemmas | ✅ closed (`bump` takes about 15 minutes) |
| `growBucketArray` and its 13 helper steps and lemmas (layout, copy, install) | ✅ closed |
| `pop()` (both cases), `partition`, `copyBottom`, `shiftDown`, `bottomMin` and the pop-side lemmas | ✅ closed |
| `takeLast` and its steps (`dropBottom`, `dropOff`, `bottomKey`, `takeAll`, `lastFacts`, `takeFacts`, `dec`) | ✅ closed |
| `removePivot` and its steps (`removeFacts`, `removeTail`, `removeAt`, `bottomShift`, `bottomShiftK`, `extendK`, `inc`) and the permutation lemmas (`removeAtPerm`, `selfSplitPerm`, `midPermAt`, `pwPerm`, `extMid`, `permMid`) | ✅ closed (`removeAt` takes about 5 minutes) |
| `bottomBound`, `geBottom`, `sliceAt`, `belowBottom`, `sepBottom`, `removeMin` | ✅ closed |
| model predicates (definitions and dependency clauses), `accessible \inv` | ✅ closed |
| `splitBottom`, `drainBottom` and their steps (`splitPrep`, `splitSet`, `splitWrite`, `splitArena`, `splitFields`, `drainStep`, `drainFinish`, `takeMin`, `makeRoom`, `ensureRoom`, the post lemmas, …) | ✅ closed (`splitWrite` about 20 minutes, `drainBottom` about 14 minutes) |

What this means:

* **`push` is verified end to end**: its functional contract and every step under it close.
* **`pop` is verified end to end**: its contract, both ways the bottom bucket can yield the
  minimum (`takeLast`: the bucket holds one key; `removePivot`: the partition moved nothing),
  and `drainBottom`/`splitBottom`, which partition the bottom bucket and split it into two
  buckets, close with everything under them.
* **How `splitBottom`/`drainBottom` were made to close (merged 2026-12-20).** The merge added gate rows
  for every lemma, predicate and dependency clause of the new code (208 `QuickHeap` rows in all;
  a settings sweep found a closing configuration for each), removed ten unused lemmas, and
  changed two tested behaviours (pivot growth to `2n + 1`; the private `partition` takes the
  bound above the bottom bucket as a fifth argument).
  * **`drainBottom` closes** (two runs, 802 s and 982 s), with class axioms switched off for the
    row (`CLASS_AXIOM_OFF`, sound: it only withholds rules). This needed:
    * the loop body moved into a helper `drainStep()` (closes, about 10 minutes), with its second
      half in `drainFinish()`, and bucket growth (`makeRoom()`) kept in the loop before it;
    * the four "old array or fresh" frame clauses grouped by allocation into two (the three
      bucket arrays always grow together), which cuts the prover's case splits from 16 to 4;
    * a lemma `basics()` that states the bookkeeping facts the loop invariant needs as plain
      atoms;
    * small helpers whose contracts say that each new array differs from the heap's arrays.
  * **`splitBottom` closes on top of `splitSet`, and `splitSet` closes** (about 400 s) on top
    of its write step `splitWrite`, and **`splitWrite` closes** (two runs, 1202 s and 1274 s).
    As a single method it did not close: the best run ended with 8 open goals, and a run with a
    128 GB heap ran out of memory after 131 minutes. It is now split into three parts:
    * `splitArena` writes the two halves into the arena (closes, about 2 minutes);
    * `splitFields` updates the bucket fields, the pivot stack and the ghost state (closes,
      about 13 minutes). Its postcondition is five named predicates (`shapePre()`, `offsPre()`,
      `coupledPre()`, `rangedPre()`, `floorsPre(kept, p)`), each the whole precondition of one
      post lemma, plus the fact that the array fields themselves are unchanged;
    * `splitWrite` itself is only a sequence of calls: `splitArena`, `splitFields`, the five
      post lemmas and `invBack`. Every precondition is then matched predicate to predicate.
  * In the gate, `splitWrite` needs a per-row limit of at least 1800 s, and four rows
    (`drainBottom`, `drainStep`, `takeMin`, `splitArena`) need a 2-million step budget.
  * Fixes found on the way:
    * Under `NON_LIN_ARITH_NONE`, KeY never expands `inRangeInt`. A call that passes a field as
      an `int` argument (`dec(nb)`) therefore cannot be proved, because the range of a field is
      not known. Helpers that read the field themselves (`nbDec()`, `nbInc()`, `npInc()`) avoid
      the argument.
    * KeY does not combine two quantified facts to get a third (pivot order plus
      `p <= pivots[np - 1]` gives `p <= pivots[i]` for every `i`). A small lemma
      (`pivotsAbove`) states the result.
    * A method with several `also` spec cases is used through a combined contract, and the
      caller then has to re-establish the large precondition once per case. One spec case
      with all postconditions works better.
    * A precondition such as `\forall int b; nb - 2 <= b && b < nb; …` does not match itself
      under `NON_LIN_ARITH_NONE`: KeY normalises it and then needs `inRangeInt` to match it
      again. Forms such as `\forall int b; b == nb - 2; …` match.
    * After a call whose frame contains `bucketCap[*]`, KeY may not see that the field
      `bucketCap` itself is unchanged. An explicit `bucketCap == \old(bucketCap)` postcondition
      fixes it.
    * Wrapping a long precondition in a model predicate protects it only while the predicate
      stays folded. Under the default class-axiom setting KeY unfolds it at once, so the
      unfolded formulas run into the problems above again. `splitWrite` closes with class axioms
      delayed (`CLASS_AXIOM_DELAYED`), not with the default setting.
  * The work changes two existing behaviours that tests check: the pivot array now grows to
    `2n + 1` slots (it could be empty before, which broke an invariant fact), and the private
    `partition` takes the bound above the bottom bucket as a fifth argument. The tests were
    updated to match; tests and the branch-coverage gate pass.
* **Lessons from the `pop` chain:**
  * KeY's quantifier heuristics do not instantiate a quantifier whose bound variable sits inside
    a sum in the trigger (`elems[off[b] + i]`), because normalisation reorders the ground term.
    Restating the fact indexed by the whole array position (`bucketData[k]`) fixes it.
  * An equation with the same term on both sides (`elems == sub(elems, …) ++ …`) must never
    become an assumption: KeY rewrites with it forever. `removeAtPerm` therefore chains two
    permutation facts by transitivity instead.
  * Writing `nb - 1` or `t + 1` in code makes KeY split on integer overflow. Small helpers
    `dec`/`inc` with exact contracts avoid that.
  * Ghost locals of type `\bigint` crash this KeY build (`ClassCastException`); ghost `\seq`
    locals work.
  * This KeY build does not know that the elements of an `int[]` lie in the 32-bit range: it
    cannot prove `a[i] <= Integer.MAX_VALUE`. The value returned by an `int` method does carry
    that range, so the working copy reads the bottom bucket through a one-line method (`dataAt`).
  * On 2026-12-19 every running KeY JVM on the build machine crashed at once with `SIGBUS` in
    the JVM's performance counters, which are memory-mapped from `/tmp/hsperfdata_<user>`; that
    directory had been emptied, most likely by a `/tmp` cleanup. Running KeY with
    `-XX:-UsePerfData` avoids the mapping.
* **Techniques that made the other rows close:**
  * per-row strategy settings, especially `NON_LIN_ARITH_NONE` (some rows close only with it,
    others only without it);
  * small `helper` steps whose contracts state exactly the predicates the next step needs;
  * lemma postconditions written in exactly the syntactic shape that appears in the goal, because
    KeY's quantifier instantiation does not use instances whose guards are only arithmetically
    implied;
  * explicit range facts such as `nb <= Integer.MAX_VALUE`, which KeY does not derive for fields.
* Every row leaves a proof file under `verify/proofs/`: the closed proof, or a partial proof for
  an open row (`--save-partial`). The directory is git-ignored; files can be re-checked with
  `key-cli replay`, but the gate never trusts a stored proof.

JML frames are exact in both classes (no `assignable \everything`). For example,
`ClassicQuickHeap.push` = `a, a[*], first, last, s, s[*], elems`, and `QuickHeap.push` =
`size_, lens[*], bucketData, bucketData[*], bucketStart, bucketCap`.

## Layout notes / verification constraints (`QuickHeap`)

Two design decisions shape the code so KeY can prove it; both are documented in
[`verify/README.md`](verify/README.md) and the design spec:

* **Flat bucket arena.** All bucket elements live in one flat `int[]`; buckets are tracked by
  `bucketStart[]` / `bucketCap[]` / `lens[]`. Storing element values (plain `int`s) keeps the array
  bookkeeping simple for the prover — the earlier per-bucket `int[][]` layout could not be handled.
* **Invariant over a ghost view.** The element/pivot chain is part of the invariant, stated over
  the ghost sequence `elems` (`ranged()`, `floors()`) rather than directly over `bucketData`.
  The invariant is a conjunction of five model-predicate atoms, so helper steps can re-establish
  them one at a time.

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
