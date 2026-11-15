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

### Current status (2026-11-15)

**6 of 14 theorems are closed** at `KEY_MAX_STEPS=150000 KEY_GUARD_S=120`.

| Status | Theorems |
|--------|----------|
| ✅ closed | both constructors, `size`, `isEmpty`, `growPivotCapacity`, `growBucketCapacity` |
| ⏸ WD-only ("normal contracts" done) | `pop` (2 WD), `classify` (32 WD), `randomIndex` (8 WD) — functionally complete |
| ⏸ WD-only, diverges in budget | `appendToBucket` (75 WD), `drainBottom` (388 WD), `growBucketArray` (20 WD), `partition` (189 WD) |
| ❗ not reachable in budget | `push` |

Every residual goal of the open theorems is a pure KeY well-definedness ("null-case") refutation —
**zero functional goals** — where a residual set is reachable. The WD obligations cannot be proven in
this KeY build (it does not carry the class-invariant non-null facts into WD branches), so they are
deferred; `Proof.closed()` still counts them, hence the honest gate shows an open theorem.
Details and the evidence table are in [`verify/README.md`](verify/README.md).

JML frames are exact (no `assignable \everything`): `push` = `size_, lens[*], bucketData,
bucketData[*], bucketStart, bucketCap`; `pop`/`drainBottom` list every counter, array reference,
and array content they touch.

## Layout notes / verification constraints

Two design decisions are driven by KeY limitations and documented in
[`verify/README.md`](verify/README.md) and the design spec:

* **Flat bucket arena.** Storing a fresh array *reference* into an array slot
  (`bucketData[b] = new int[...]`) creates `arrayStoreValid` WD goals KeY cannot close; the flat
  arena stores only primitive `int` values, so every array-store WD goal is trivial.
* **WD-safe class invariant.** KeY's invariant well-definedness check cannot discharge the nested
  element read `bucketData[bucketStart[b]+j]`, so the element/pivot chain is carried by the
  operation contracts (notably `drainBottom`) instead of the public invariant.

## Project layout

```
src/main/java/edu/kit/quickheap/QuickHeap.java   # the verified implementation + JML specs
src/test/java/edu/kit/quickheap/                 # JUnit 5 tests
verify/                                         # KeY gate: verify.sh, contracts.list, project.key,
                                                #   proofs/, tools/ (downloaded), goalviewer, smtprobe
docs/                                           # design spec, KeY interface notes, task plan
```
