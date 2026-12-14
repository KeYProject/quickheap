# QuickHeap — Design Spec

**Date:** 2026-11-11
**Status:** Approved (user sign-off on variant, key type, pivot randomness, KeY scope, empty-B′ termination change, no `peek()`, Gradle build, KeY run by agent)

**Implementation status (2026-12-14):** this is the approved design, not a status report. The
implementation is a single class with a seeded **LCG** (there is no separate `XorShift64.java`),
verification is **partial (7/14 closed; no element-moving contract closed)** — see
[`README.md` → Verification status](../../README.md#verification-status-authoritative-2026-12-14)
— and the planned `IntHeap`/`Bench`/`results/`/`verifyKey` artifacts were not built. The pipeline
in §8 as built is `verify/verify.sh` + `verify/project.key`; `verify/quickheap.key` is a legacy
stub.

## 1. Goal

Implement a **verifiable QuickHeap** in Java. Success criteria, in priority order:

1. **Verified with KeY** (most important): full functional correctness of the core
   operations proved by the KeY deductive verifier, with reproducible, committed proofs.
2. **Extensive test suite**: unit, randomized differential, and structural tests.
3. **Efficient**: competitive with `java.util.PriorityQueue` on paper-style workloads,
   cache-friendly, amortized O(log n) push / O(1) amortized pop (expected).

## 2. Background & references

- Original QuickHeap: Gonzalo Navarro & Rodrigo Paredes, *On Sorting, Heaps, and Minimum
  Spanning Trees*, Algorithmica 57:585–620, 2010. DOI 10.1007/s00453-010-9400-6.
  (`references/s00453-010-9400-6.pdf` + extracted `references/original-quickheap.txt`)
- Reconsidered variant: Johannes Breitling, Ragnar Groot Koerkamp, Marvin Williams,
  *SimdQuickHeap: The QuickHeap Reconsidered*, ESA 2026, arXiv:2604.25681v3.
  Implemented per its Algorithm 1 ("scalar design", Section 4.1).

We implement the **scalar SimdQuickHeap** variant: a separate *decreasing pivots array*
and one *buffer per bucket*; `push` = binary-search first pivot ≤ x then append;
`pop` = repeatedly partition the bottom bucket until it holds one element, then remove it.

## 3. Decisions (confirmed with user)

| Decision | Choice | Rationale |
|---|---|---|
| Variant | Scalar SimdQuickHeap | Simple structure; simplest invariants to machine-verify; fast |
| Element type | Primitive `int` keys | KeY JML generics support is experimental; ints keep proofs tractable |
| Pivot selection | Random (own LCG, `randomIndex` in `QuickHeap`), **verified abstractly** via range contract | "KeY can deal with non-determinism": correctness is pivot-agnostic |
| KeY scope | Full functional correctness | pop returns a *global minimum*, multiset shifts by exactly ±1, invariants preserved, termination |
| Build tool | **Gradle** (Kotlin DSL, wrapper committed) | User preference |
| KeY execution | Agent downloads pinned KeY release, proves headless, commits proofs | User preference |
| `peek()`/`top()` | Excluded from verified core | Paper's `findMin` is destructive; adds proof surface without need |
| Empty-B′ handling | **Deviation from paper**: remove-and-return the pivot | Needed for KeY termination proof; strictly no worse than paper's repick |

## 4. Data layout

All state lives in plain arrays + explicit counters (KeY-friendly; Java 11 source level
for verified code, no generics/lambdas/library collections).

**Flat bucket arena (2026-11-15, deviation from an `int[][]` design).** All bucket elements
live in a single flat arena; bucket bookkeeping is three parallel arrays:

```
pivots[]      :  pivots[0] >= pivots[1] >= ... >= pivots[np-1], np = number of pivots
bucketData[]  :  flat arena holding every bucket's elements
bucketStart[] :  bucket b's region starts at bucketStart[b]
bucketCap[]   :  bucket b's region has capacity bucketCap[b] (lens[b] <= bucketCap[b])
lens[]        :  lens[b] = number of elements in bucket b
size_         :  total number of elements = Σ lens[b]
```

Invariant: `bucketStart.length == bucketCap.length == lens.length >= nb`; for every `b < nb`:
`0 <= bucketStart[b] && 0 <= bucketCap[b] && 0 <= lens[b] && lens[b] <= bucketCap[b] &&
bucketStart[b] + bucketCap[b] <= bucketData.length`; neighbouring regions are separated:
`bucketStart[b] + bucketCap[b] <= bucketStart[b+1]`.

**Why flat (KeY constraint, ruling 2026-11-15).** Storing a *reference to a freshly allocated
array* into an array slot (`bucketData[b] = new int[...]`) generates an `arrayStoreValid`
WD obligation that needs dynamic-type reasoning; KeY 3.0.0-rc (and 3.1.0-dev) leave such goals
open, and the SMT integration returns spurious counterexamples because `arrayStoreValid`/`created`
are uninterpreted in the translation. The flat arena stores only primitive `int` values, so every
array-store WD obligation is trivial (exactly why `growPivotCapacity` proved while the old
`growBucketArray` did not). Region growth rebuilds the arena: bucket b's capacity doubles and all
live elements are re-laid out (this also compacts away abandoned gaps, keeping the arena bounded).

**Class invariant vs. element chain (KeY WD constraint, ruling 2026-11-15).** The JML class
invariant holds only the memory-safety/bookkeeping facts above (nulls, lengths, regions,
separation, size sum, non-empty buckets). The *element/pivot chain*

```
∀ b < nb: ∀ j < lens[b]:  (b < np ⇒ pivots[b] ≤ bucketData[bucketStart[b]+j])
                        ∧ (0 < b ⇒ bucketData[bucketStart[b]+j] ≤ pivots[b-1])
```

is deliberately **not** in the class invariant. KeY's class-invariant well-definedness obligation
cannot discharge the array-index WD of that nested element read (it does not assume sibling
invariant conjuncts, and `created` does not imply non-null), so including it blocks *every*
contract proof — including trivial ones such as `size`/`isEmpty` (verified by bisection). The
chain is instead carried in the operation contracts that reason about elements — principally
`drainBottom`, whose `requires`/`ensures` state it in full (those WD goals are `\sum`-shaped, not
the invariant WD, and are tractable). This keeps the algorithm's element-level structure fully
specified and proved where it is used, while keeping the class-invariant WD closable.


Bucket growth doubles the target bucket's capacity when it is full (amortized O(1) append). When
partition splits the bottom bucket, the kept prefix shrinks to `lens = kept` and the moved
elements take the vacated tail `[start + kept, start + len)` as the new bottom region — no arena
reallocation during `pop`.

### Chain invariant (object invariant, JML)

For 0-based indices, with `nb = np + 1`:

- indexing: `0 <= np` and `nb == np + 1`; `lens`/`pivots`/`bucketStart`/`bucketCap` non-null,
  `bucketData` non-null; `\forall b < nb: 0 <= lens[b] && lens[b] <= bucketCap[b] &&
  bucketStart[b] + bucketCap[b] <= bucketData.length`; neighbouring regions separated
  (`bucketStart[b] + bucketCap[b] <= bucketStart[b+1]`); `np <= pivots.length`.
  (Plain `int` keys need no value well-definedness constraints.)
- pivots non-increasing: `\forall i, 0 <= i && i+1 < np: pivots[i] >= pivots[i+1]`.
  (Not strict: when duplicate keys exist, a popped pivot value can equal the previous
  pivot; strictness would be violated.)
- chain: for every bucket `b < nb` and every stored element `bucketData[bucketStart[b] + i]`:
  `b < np  ==>  bucketData[bucketStart[b] + i] >= pivots[b]` (bucket sits above its pivot), and
  `b > 0   ==>  bucketData[bucketStart[b] + i] <= pivots[b-1]` (bucket sits below the previous pivot).
  The bottom bucket `nb-1` has the strongest upper bound (`pivots[np-1]`) and hence holds
  the globally smallest elements.
- liveness: every non-bottom bucket has at least one element
  (`\forall b < nb-1: 1 <= lens[b]`); the bottom bucket may be empty only when the whole
  structure is empty (`size_ == 0 <==> (nb == 1 && lens[0] == 0)`).

## 5. Operations

### 5.1 `void push(int x)`

1. `b := classify(x)`: smallest index with `pivots[i] <= x`; if none, `b = np` (bottom).
   Implemented as one binary-search loop (provable O(log np)).
2. Append `x` to bucket `b`; `lens[b]++`, `size_++`.

Effects (theorems to prove): invariant preserved; `count(v)` becomes
`count(v) + (v == x)` for every value `v`; `size_` increases by 1.

### 5.2 `int pop()`

Precondition: `size_ > 0` (`requires 0 < size_`).

```
while (lens[nb-1] > 1):
    pidx := pivotIndex(lens[nb-1])            // 0 <= pidx < lens[nb-1]  (random)
    (kept, moved) := partition(bottomBucket, lens[nb-1], pidx)   // B' = moved elements
    if moved.len > 0:
        push B' as new bottom bucket; push pivot value onto pivots  (nb++, np++)
    else:
        // partition proved pivot is a minimum of the bottom bucket => global minimum
        remove element at pidx (compact left), lens[nb-1]--
        return pivot
// here lens[nb-1] == 1
x := bucketData[nb-1][0]
nb--; np--                     // drop bottom bucket and its pivot
return x
```

### 5.3 `partition` (private; the correctness heart)

Given bucket `B`, `len`, pivot index `pidx` (pivot `p := B[pidx]`, copied before writes),
one scan with write heads `k` (kept) and `m` (moved), writing to a fresh `moved` array:

```
k := 0; m := 0
for j in [0, len):
    if B[j] < p || (j > pidx && B[j] <= p): moved[m++] := B[j]
    else:                                   B[k++] := B[j]
return k, m          // kept region is B[0..k), moved is cp: moved[0..m)
```

Postcondition (contract): `k + m == len`; every kept element is `>= p` with the pivot
itself retained; every moved element is `< p` or (`== p` and was stored after `pidx`);
the multiset of (kept ⊕ moved) equals the multiset of the original bucket. And:
`m == 0  <=>  p` is a minimum of the bucket (i.e. `\forall j: B[j] >= p`).

### 5.4 `size()`, `isEmpty()`

Pure, trivially specified.

## 6. Deviations & their justification

1. **Empty-B′ ⇒ return the pivot** (paper repicks). Correctness: `m == 0` — combined with
   the chain invariant that the bottom bucket holds the globally smallest elements —
   proves the pivot is a *global* minimum. Efficiency: waste-free; empty-B′ occurs only
   when the random pivot already is the bucket minimum (prob. ≈ 1/|B|). Termination:
   every loop iteration makes the bottom bucket strictly smaller or exits ⇒ `decreases`
   clause `lens[nb-1]` is well-founded under *any* pivot choice.
2. **RNG inside the class, not `java.util.Random`.** So the pivot-index contract
   `0 <= \result < len` is provable from a handful of arithmetic steps (mask + modulo),
   and callers see the contract abstractly (which is KeY's "non-determinism").
3. **No `peek()`.** Out of verified scope.

## 7. JML / KeY proof architecture

### 7.1 Specification language (JML\* / KeY dialect)

- Comprehensions: `(\num_of int b, i; …; e)` / `(\sum int …; …; …)` for multiset counts.
- Model methods with restricted bodies (`return` / nested `if`) for helpers such as
  `isHealthy()` used both by KeY and by the test suite (introspection).
- Loop contracts: `loop_invariant`, `assignable`, `decreases`.

### 7.2 Theorems (each a closed KeY proof, committed as `.proof` + script)

| # | Theorem | Kind |
|---|---|---|
| T1 | `QuickHeap.randomIndex(len)` returns index in `[0, len)` | method contract |
| T2 | `partition` contract incl. multiset(cp ⊕ kept) = multiset(original) and `m==0 ⇒ pivot is min` | method contract |
| T3 | `push` preserves invariant, `size_` exact, `count(v)` shifts by `+(v==x)` | method contract |
| T4 | `pop` terminates, preserves invariant, `size_` exact, result present in pre-state, result is global minimum, `count(v)` shifts by `-(v==\result)` | method contract |
| T5 | Constructor establishes invariant | method contract |
| T6 | `size`/`isEmpty` pure & exact | method contract |

Loop invariants needed: binary search (T3); partition scan (T2, carries the multiset-split
argument); the pop `while` (T4, carries the chain invariant, size bookkeeping, and the
min-result argument; `decreases lens[nb-1]`).

The "result is a global minimum" argument in T4 has two cases:
- natural exit (`lens[nb-1] == 1`): sole bottom element is ≤ everything above by chain.
- early exit (`m == 0`): partition postcondition + chain.

### 7.3 Intentional verification-friendly coding style

- Direct array access, explicit counters, no library calls in verified code;
- helper methods get precise contracts; nothing is `\problematic` unless unavoidable;
- `assignable` clauses kept tight (frame reasoning).

## 8. Verification pipeline (tooling)

- **KeY**: pinned official release from `github.com/KeYProject/key` (exact version chosen
  at setup, recorded in `verify/README.md`); Java 17+ runtime (we have 21).
- As-built layout: `verify/project.key` (canonical KeY `\settings` + `\javaSource`),
  `verify/contracts.list` (canonical contract name → theorem id), `verify/verify.sh`,
  `verify/tools/key-cli/key-cli.jar` (committed), and git-ignored `verify/proofs/*.proof`
  audit files. `verify/quickheap.key` is a legacy Task 2 stub, not part of the gate.
- Runner: `bash verify/verify.sh` (optionally via `make -C verify check`) proves every theorem
  fresh by canonical contract name, writes a proof per row, and exits non-zero unless every
  `KEY_RESULT` status is `closed`. The planned Gradle `verifyKey` task was **not** implemented.
- Proofs are re-proved from scratch by the gate; saved `.proof` files are a replay/audit
  by-product, not the trust source, and are not committed.

## 9. Testing (JUnit 5)

- **Unit**: empty/singleton; all-equal; duplicates; negative/zero/`Integer.MIN_VALUE`/
  `Integer.MAX_VALUE`; strictly ascending and descending push sequences (worst case for
  pivot/bucket balance); mixed; pop-until-empty; alternating push/pop; growth beyond
  initial capacity; many-bucket scenarios.
- **Differential**: seeded `Random` driving both `QuickHeap` and
  `java.util.PriorityQueue`, asserting identical pop sequences, for many seeds, sizes up
  to ~10⁵ ops, including duplicates.
- **Structural**: after every mutation, `isHealthy()` (chain invariant, pivot ordering,
  size consistency) holds — mirrors the KeY invariant.
- **Determinism**: same seed ⇒ same pop sequence (LCG-seeded RNG).

## 10. Benchmarks (paper-style workloads, informational)

- Workloads: HeapSort (`push^n; pop^n`), MonotoneWiggle, RandomWiggle (paper §5.1),
  for n up to ~10⁶; keys i32.
- Metrics: mean ns/op for push and pop; comparisons counted (instrumented counter);
  compared against `java.util.PriorityQueue` and a hand-rolled binary `IntHeap`.
- Reported in `README.md`; **no assert-based timing in CI** (flaky); structural and
  correctness tests are the CI gates.

## 11. Project structure (Gradle)

```
quickheap-java/
  settings.gradle.kts, build.gradle.kts, gradle/wrapper/, gradlew
  src/main/java/edu/kit/quickheap/QuickHeap.java         (verified core, JML)
  src/main/java/edu/kit/quickheap/XorShift64.java        (planned only; RNG is in QuickHeap)
  src/main/java/edu/kit/quickheap/IntHeap.java           (planned only; not implemented)
  src/main/java/edu/kit/quickheap/bench/Bench.java       (planned only; not implemented)
  src/test/java/edu/kit/quickheap/QuickHeapTest.java     (unit + structural)
  src/test/java/edu/kit/quickheap/QuickHeapDifferentialTest.java (vs PriorityQueue)
  verify/       (project.key, contracts.list, verify.sh, Makefile, tools/key-cli/,
                 proofs/ [git-ignored]; quickheap.key is a legacy stub)
  docs/superpowers/specs/2026-11-11-quickheap-design.md
  references/   (papers)
  .gitignore
```

## 12. Risks & mitigations

| Risk | Mitigation |
|---|---|
| pop's full correctness proof too hard for KeY automation | Iterative: start from T1/T2/T3; strengthen loop invariants/scripts; fall back recorded only if genuinely unresolvable (user said full correctness is the point) |
| `\num_of`/`\sum` reasoning over arrays blows up | Keep counts on small helper predicates; use sum-splitting lemmas as proof scripts; partition written to make kept⊕moved explicit |
| KeY version/CLI drift | Pin exact release; record version; scripts self-contained |
| Benchmark noise | Informational only; median-of-runs methodology documented |
| Duplicate keys edge (partition tie rule) | Covered by unit/differential tests and by T2's precise tie postcondition |
