# QuickHeap — a KeY-verified min-order QuickHeap over `int` keys

A single-class implementation (`edu.kit.quickheap.QuickHeap`) of a **QuickHeap** priority queue
over primitive `int` keys, in the *scalar SimdQuickHeap* layout (Breitling / Groot Koerkamp /
Williams, ESA 2026, arXiv:2604.25681; derived from the QuickHeap of Navarro &amp; Paredes,
*Algorithmica* 57:585–620, 2010).

The code is written for Java 11, uses only primitives and plain arrays (no generics, lambdas, or
library collections), and is annotated with **JML specifications** so its functional correctness
can be checked with the **KeY** interactive theorem prover. The verification gate is honest:
a proof only counts when KeY's `Proof.closed()` reports it closed.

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
* For verification only: `verify/tools/key-cli/key-cli.jar` — the requirements-conformant KeY
  headless CLI ([`docs/keY-interface-requirements.md`](docs/keY-interface-requirements.md)),
  bundling KeY 3.1.0-dev. Committed in-repo, so verification has zero downloads.

## Build & test

```bash
./gradlew test            # 22 JUnit 5 tests (differential, determinism, structure, stress)
./gradlew classes         # compile the verified sources
```

## Verification

The gate is `verify/verify.sh`: it proves every theorem in
[`verify/contracts.list`](verify/contracts.list) from scratch with `key-cli` and fails unless all
are `Proof.closed()` (machine-reported as `KEY_RESULT` `status: "closed"`). Settings ride in the
load file [`verify/project.key`](verify/project.key).

```bash
bash verify/verify.sh                       # honest matrix, 150k steps / 120 s each
KEY_MAX_STEPS=150000 KEY_GUARD_S=120 bash verify/verify.sh   # the numbers in this README
```

* [`verify/README.md`](verify/README.md) — CLI reference, settings findings, theorem table, and
  recorded KeY limitations.
* [`docs/jml-specification.md`](docs/jml-specification.md) — report explaining the JML
  specification (class invariant conjunct by conjunct, every method contract, loop invariants,
  frames, and the remaining obligation families).
* [`docs/keY-interface-requirements.md`](docs/keY-interface-requirements.md) — the KeY headless
  interface spec `key-cli` implements.
* [`verify/goalviewer/GoalViewer.java`](verify/goalviewer/GoalViewer.java) / `verify/smtprobe`
  — open-goal classification and Z3-verdict diagnostics.
* `verify/scripts/<theorem>.pscript` — optional per-theorem tactic scripts (none currently).

### Verification status (2026-11-22)

Each contract below is proved fresh through KeY's `Proof.closed()` gate with the in-repo
`key-cli` (KeY 3.1.0-dev; `KEY_MAX_STEPS=150000`, 120 s per-contract timeout).
**7 of 14 are verified.** The `randomIndex` row is closed by a documented arithmetic lemma
layer (range facts for `jmod`/`jdiv`/unsigned shift as `userTaclets1` problem taclets); see
[`verify/README.md`](verify/README.md#lemma--trust-layer-user-taclets-2026-11-21). Every row also
leaves a proof file under `verify/proofs/` — the closed proof, or a partial proof for an open row
(`--save-partial`) — git-ignored and re-checkable with `key-cli replay`.

| Contract | Status | Time |
|----------|--------|------|
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::QuickHeap(long)].JML normal_behavior operation contract.0` | closed | 6 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::QuickHeap()].JML normal_behavior operation contract.0` | closed | 6 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::size()].JML normal_behavior operation contract.0` | closed | 2 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::isEmpty()].JML normal_behavior operation contract.0` | closed | 2 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::growPivotCapacity()].JML normal_behavior operation contract.0` | closed | 9 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::growBucketCapacity()].JML normal_behavior operation contract.0` | closed | 17 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::randomIndex(int)].JML normal_behavior operation contract.0` | closed | 3 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::push(int)].JML normal_behavior operation contract.0` | open | 120 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::appendToBucket(int,int)].JML normal_behavior operation contract.0` | open | 75 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::partition([I,int,int,[I)].JML normal_behavior operation contract.0` | open | 93 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::growBucketArray(int)].JML normal_behavior operation contract.0` | open | 120 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::drainBottom()].JML normal_behavior operation contract.0` | open | 120 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::pop()].JML normal_behavior operation contract.0` | open | 17 s |
| `edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::classify(int)].JML normal_behavior operation contract.0` | open | 10 s |

The `open` rows are goals KeY leaves open (see [`verify/README.md`](verify/README.md) for the
per-theorem evidence). `classify` and `pop` leave only null-case goals (`==> field = null`, the
normal form of the branch hypothesis `field != null`); `classify`'s index-out-of-bounds branch is
closed by carrying `np < pivots.length` in its loop invariant. The other open rows leave functional
`\sum`/array-content obligations.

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
src/test/java/edu/kit/quickheap/                 # JUnit 5 tests
verify/                                         # KeY gate: verify.sh, contracts.list, project.key,
                                                #   proofs/, tools/ (downloaded), goalviewer, smtprobe
docs/                                           # JML report, design spec, KeY interface notes, task plan
```
