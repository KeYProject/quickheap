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
* For verification only: the `key-citool` 1.7.0 `-all` bundle (KeY 3.0.0-rc).

## Build & test

```bash
./gradlew test            # 22 JUnit 5 tests (differential, determinism, structure, stress)
./gradlew classes         # compile the verified sources
```

## Verification

The gate is `verify/verify.sh`: it proves every theorem in
[`verify/contracts.list`](verify/contracts.list) from scratch with `key-citool` and fails unless all
`Proof.closed()`. Settings ride in the load file [`verify/project.key`](verify/project.key).

```bash
# after downloading the -all asset to verify/tools/key-citool-1.7.0/
# (see https://github.com/wadoon/key-citool/releases/tag/v1.7.0)
bash verify/verify.sh                       # honest matrix, 100k steps / 600 s each
KEY_MAX_STEPS=150000 KEY_GUARD_S=120 bash verify/verify.sh   # the numbers in this README
```

* [`verify/README.md`](verify/README.md) — CLI reference, settings findings, theorem table, and
  recorded KeY limitations.
* [`docs/keY-interface-requirements.md`](docs/keY-interface-requirements.md) — how the project
  uses the ci-tool/KeY interface.
* [`verify/goalviewer/GoalViewer.java`](verify/goalviewer/GoalViewer.java) / `verify/smtprobe`
  — open-goal classification and Z3-verdict diagnostics.
* `verify/scripts/<theorem>.pscript` — optional per-theorem tactic scripts, used automatically
  when present.

### Verification status (2026-11-15)

**6 of 14 contracts are formally verified.** Run at `KEY_MAX_STEPS=150000 KEY_GUARD_S=120`,
each proof checked via KeY's `Proof.closed()`.

| Theorems proved ✅ | Theorems still open ❌ |
|---------------------|------------------------|
| constructor (default seed) | `push` |
| constructor (explicit seed) | `appendToBucket` |
| `size` | `classify` |
| `isEmpty` | `pop` |
| `growPivotCapacity` | `drainBottom` |
| `growBucketCapacity` | `partition` |
| | `randomIndex` |
| | `growBucketArray` |

The verified proofs cover the constructors and all memory-safety / bookkeeping operations. Work on
the remaining eight algorithmic contracts (element insertion, partitioning, and the drain/pop
machinery) is in progress; see [`verify/README.md`](verify/README.md) for per-theorem details and
the blocking KeY limitation.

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
docs/                                           # design spec, KeY interface notes, task plan
```
