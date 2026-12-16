# QuickHeap — a min-order QuickHeap over `int` keys, partially KeY-verified

A single-class implementation (`edu.kit.quickheap.QuickHeap`) of a **QuickHeap** priority queue
over primitive `int` keys, in the *scalar SimdQuickHeap* layout (Breitling / Groot Koerkamp /
Williams, ESA 2026, arXiv:2604.25681; derived from the QuickHeap of Navarro &amp; Paredes,
*Algorithmica* 57:585–620, 2010).

The code is written for Java 11, uses only primitives and plain arrays (no generics, lambdas, or
library collections), and is annotated with **JML specifications** so its functional correctness
can be checked with the **KeY** interactive theorem prover. **The verification is partial:
8 of 14 heap contracts and the `splitSizeAt`/`splitCountAt` lemmas are closed (10 of 16 gate
rows)** (both constructors, `size`, `isEmpty`, `classify`, `growPivotCapacity`,
`growBucketCapacity`, `randomIndex`, and the two split lemmas). Since 2026-12-16 the gate uses
**no user-supplied taclets**: the former arithmetic "trust layer" was unsound and has been removed
(see below). **No element-moving contract is closed**: `push`,
`appendToBucket`, `partition`, `growBucketArray`, `drainBottom`, and `pop` are open. In
particular, `pop`'s current contract only states `size_ == \old(size_) - 1` (and that proof is
open); it does not specify that the returned value is a minimum or that exactly one occurrence was
removed. The gate
is honest: a proof only counts when KeY's `Proof.closed()` reports it closed, machine-readably
as `KEY_RESULT status: "closed"`.

## Data structure

* `push(int x)` — insert a key.
* `pop()` — remove and return a *global minimum* (guarantees `0 < size()`).
* `size()` / `isEmpty()` — element count queries.

All elements live in a single flat `int[]` arena; `bucketStart[]` / `bucketCap[]` / `lens[]`
partition it into `nb = np + 1` buckets separated by a non-increasing pivot array `pivots[]`.
Every element of bucket `b` is `>= pivots[b]` (above its pivot) and `<= pivots[b-1]` (below the
previous pivot), so the bottom bucket always holds the globally smallest elements. `pop` splits the
bottom bucket around a random (seeded-LCG) pivot until it holds one element, then returns it.

See [`docs/superpowers/specs/2026-11-11-quickheap-design.md`](docs/superpowers/specs/2026-11-11-quickheap-design.md)
for the full design rationale.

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
./gradlew test            # 90 JUnit 6 tests (differential, determinism, structure, stress, branch coverage)
./gradlew check           # tests + JaCoCo 100% branch-coverage gate
./gradlew classes         # compile the verified sources
```

The build uses **JUnit 6.1.3** and **JaCoCo 0.8.12**. `./gradlew check` enforces 100% branch
coverage of the production code (no exclusions, threshold `COVEREDRATIO = 1.0` for `BRANCH`).

CI (`.gitlab-ci.yml`) runs `./gradlew check` as a **blocking** `test` job and the KeY gate as a
**non-blocking** `verify` job while the gate is still red (10/16 gate rows; 8/14 heap contracts).
Flip `allow_failure` on `verify`
once every contract in `verify/contracts.list` is closed.

## Verification

The gate is `verify/verify.sh`: it proves every theorem in
[`verify/contracts.list`](verify/contracts.list) from scratch with `key-cli` and fails unless all
are `Proof.closed()` (machine-reported as `KEY_RESULT` `status: "closed"`). Settings ride in the
load file [`verify/project.key`](verify/project.key).

```bash
bash verify/verify.sh                       # honest matrix, 150k steps / 120 s each (defaults)
KEY_MAX_STEPS=150000 KEY_GUARD_S=120 bash verify/verify.sh   # same run, spelled out explicitly
```

The script exits non-zero while any contract is open (currently 10/16 gate rows closed), so a failing run is
the expected outcome today. Only its `KEY_RESULT` lines and exit status are authoritative;
timings and residual goal counts quoted in prose are samples and vary by machine, engine build,
step budget, and timeout.

* [`verify/README.md`](verify/README.md) — CLI reference, settings findings, per-contract evidence,
  key-cli provenance/trust note, and recorded KeY limitations.
* [`docs/jml-specification.md`](docs/jml-specification.md) — report explaining the JML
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

### Verification status (authoritative, 2026-12-16)

This table is the **status of record**; [`verify/README.md`](verify/README.md) carries the
supporting evidence, settings findings, and residual analysis. Every contract is proved fresh
through KeY's `Proof.closed()` gate with the in-repo `key-cli` (KeY 3.1.0-dev; default
`KEY_MAX_STEPS=150000`, 120 s per-contract timeout). **10 of 16 gate rows are closed: the 8 heap
rows below plus the `splitSizeAt` and `splitCountAt` lemmas.** Rows are proven by canonical contract name as listed in
[`verify/contracts.list`](verify/contracts.list).

A 2026-12-14 static-core verification spike intended to raise this number was a **no-go**: static
methods still left array-parameter null goals, the `bsum`/snapshot family did not close, and the
arithmetic facts did not close without the custom trusted layer. The heap status after the spike was 7/14
(9/16 with the split lemmas); the sound-gate changes of 2026-12-16 brought it to **8/14 (10/16)**; see
[`docs/superpowers/specs/2026-12-14-static-core-spike-result.md`](docs/superpowers/specs/2026-12-14-static-core-spike-result.md).

| Contract | Status |
|----------|--------|
| `QuickHeap(long)` (seeded constructor) | ✅ closed |
| `QuickHeap()` (default constructor) | ✅ closed |
| `size()` | ✅ closed |
| `isEmpty()` | ✅ closed |
| `growPivotCapacity()` | ✅ closed |
| `growBucketCapacity()` | ✅ closed |
| `randomIndex(int)` | ✅ closed (no user taclets; `Math.floorMod` library contract) |
| `classify(int)` | ✅ closed (pairwise pivot sortedness) |
| `splitSizeAt(int)` (verification lemma) | ✅ closed (one-step `bsum` size split; used by `appendToBucket`) |
| `splitCountAt(int)` (verification lemma) | ✅ closed (one-step `bsum` multiset-count split; used by `appendToBucket`) |
| `push(int)` | ❌ open |
| `appendToBucket(int,int)` | ❌ open |
| `partition(int[],int,int,int[])` | ❌ open |
| `growBucketArray(int)` | ❌ open |
| `drainBottom()` | ❌ open |
| `pop()` | ❌ open (contract states only `size_ == \old(size_) - 1`) |

Interpretation:

* **No element-moving contract is closed.** `push`, `appendToBucket`, `partition`,
  `growBucketArray`, `drainBottom`, and `pop` all leave proof goals open, so the heap's
  functional behaviour (minimum returned, multiset shift) is **not** KeY-verified.
* `pop()`'s contract at
  [`QuickHeap.java`](src/main/java/edu/kit/quickheap/QuickHeap.java) states only the size
  decrease. It says nothing about the returned value or about element preservation, and its proof
  is open. The `drainBottom()` helper carries a richer contract, but that proof is open too.
* `randomIndex` is closed with KeY's standard rule base; the earlier trusted taclet layer was
  unsound and is removed.
* `classify` and `pop` leave an **open goal** whose succedent is a null disjunction
  (`bucketStart = null ∨ … ∨ self = null`) while the antecedent carries `created(...) = TRUE` /
  `wellFormed(heap)` facts. Reading that as "the branch assumes the fields are non-null, so this is
  only a null-safety side condition" is a **diagnostic interpretation** (the GoalViewer heuristic
  plus a normal-form argument), not a proof: the cited non-null hypotheses are not visibly in the
  antecedent. The Lean file `verify/lean/QuickHeapResiduals.lean` proves a tautology under
  *assumed* non-nullness and does not close the actual residual. These rows therefore remain
  **open**; this note does not claim these goals are functional bugs. The other open rows
  additionally leave `\sum`/array-content obligations. See [`verify/README.md`](verify/README.md)
  for per-contract evidence; residual counts are sample/engine-dependent.
* Every row leaves a proof file under `verify/proofs/` — the closed proof, or a partial proof for
  an open row (`--save-partial`). The directory is git-ignored; files can be re-checked with
  `key-cli replay`, but the gate never trusts a stored proof.

JML frames are exact (no `assignable \everything`): `push` = `size_, lens[*], bucketData,
bucketData[*], bucketStart, bucketCap`; `pop`/`drainBottom` list every counter, array reference,
and array content they touch.

## Layout notes / verification constraints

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
src/main/java/edu/kit/quickheap/QuickHeap.java   # the verified implementation + JML specs
src/test/java/edu/kit/quickheap/                 # JUnit 6 tests (90; 100% branch coverage)
verify/                                         # KeY gate: verify.sh, contracts.list, project.key,
                                                #   proofs/, tools/key-cli (committed jar), goalviewer,
                                                #   smtprobe; Makefile wraps verify.sh; sweep.sh and
                                                #   quickheap.key are legacy/historical
docs/                                           # JML report, design spec, KeY interface notes, task plan
```
