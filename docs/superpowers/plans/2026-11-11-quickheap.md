# KeY-Verified QuickHeap Implementation Plan

> **Execution status (2026-12-14): partially executed; not a status report.** The authoritative
> verification status is
> [`README.md` → Verification status](../../../README.md#verification-status-authoritative-2026-12-14).
> Tasks 1–4 are done. Tasks 5–7 wrote the specs and helpers, but after the 2026-11-12 soundness
> incident only 7/14 contracts are closed: `partition` and `push` are open, and the helper chain is
> only partially closed. Tasks 8–9 exist as contracts (`pop` + `drainBottom`) but both proofs are
> open, and `pop` still only ensures the size decrease. Task 10 (`IntHeap`, `Bench`, `results/`,
> `verifyKey`) was not implemented and is out of scope for the current state. Historical text below
> also refers to `verify/quickheap.key` (now a legacy stub) and to a "committed proofs" workflow
> that the current gate does not use.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal (original; not achieved):** A Java QuickHeap (scalar SimdQuickHeap from arXiv:2604.25681) with full functional correctness verified by KeY, an extensive JUnit test suite, and paper-style benchmarks. Current state: tests exist; verification is partial (7/14); benchmarks were not built.

**Architecture:** One class `edu.kit.quickheap.QuickHeap` over plain arrays + counters (pivots + per-bucket buffers), a seeded **LCG** RNG whose pivot-index contract is the only non-deterministic point (the intended result is that `pop` is proved for *any* pivot index). JML\* specs with comprehension-based multiset counts; the current gate re-proves each theorem fresh with `key-cli` via `verify/verify.sh` and saves `.proof` files only as git-ignored audit artifacts; Gradle build with JUnit 5 tests. The planned `verifyKey` task was never implemented.

**Tech Stack:** Java 11 source level (KeY-parsed; Gradle toolchain JDK 21), JML\* / KeY (pinned release, chosen in Task 2), Gradle Kotlin DSL + wrapper, JUnit 5, JShell-free plain arrays.

**Spec:** `docs/superpowers/specs/2026-11-11-quickheap-design.md` (approved). Plan arguments from it; executors read both.

## Execution status

| Task | Status (2026-12-14) | Current evidence |
|---|---|---|
| 1 | ✅ done | Gradle build + wrapper; tests run |
| 2 | ✅ done | headless KeY spike; driver later replaced by key-cli (see `verify/README.md`) |
| 3 | ✅ done | `QuickHeap.java` + unit/structure tests |
| 4 | ✅ done | differential/determinism/stress tests (22 JUnit tests total) |
| 5 | ✅ done; closed | both constructors, `size`, `isEmpty`, and `randomIndex` are 5 of the 7 closed contracts |
| 6 | ⚠️ contract implemented; **proof open** | `partition` contract exists; `KEY_RESULT` reports open |
| 7 | ⚠️ contracts implemented; **partially closed** | `growPivotCapacity`/`growBucketCapacity` closed; `push`, `classify`, `appendToBucket`, `growBucketArray` open |
| 8 | ⚠️ contract implemented; **proof open** | `pop()` + `drainBottom()` contracts exist; `pop` only ensures `size_ == \old(size_) - 1` |
| 9 | ⛔ not achieved | no minimum/removal/multiset ensures for `pop`; no closed proof |
| 10 | ⛔ not implemented / out of scope | no `IntHeap`, `Bench`, `results/`, or `verifyKey` |

The per-step checkboxes below are the original plan and are kept for history. Where a step's
acceptance criterion was "proof closed", a checked box records what the executor believed at the
time; it is **not** a statement that the contract is closed under the current honest gate. In
particular, the 2026-11-12 soundness incident invalidated the earlier partition/push "closed"
results (see `verify/README.md`).

Ship-it gate each task was: `./gradlew test --rerun` green **and** `bash verify/verify.sh` →
`ALL PROOFS CLOSED`. That gate **currently fails by design**: 7/14 contracts are closed, so the
ship criterion is unmet. Tasks 8–10 briefs below carry pre-flight notes learned in Tasks 5–7
(JML/KeY ground truth); read them before starting.

## Global Constraints

- Package `edu.kit.quickheap`; verified sources in `src/main/java/edu/kit/quickheap/`.
- Verified classes contain **no generics, no lambdas, no enums, no library collections, no `System.arraycopy`, no `java.util.Random`** — only arrays, `int`, `long`, `if`/`while`/`for`, plain calls.
- `QuickHeap` element type is primitive `int`; duplicates are legal and expected.
- Java 11 `--release` for `src/main`; JUnit 5 (jupiter) wired via `useJUnitPlatform()`; toolchain 21.
- KeY version is *pinned and recorded in `verify/README.md`*; the current gate re-proves fresh with `key-cli` and saves `.proof` files as **git-ignored** audit artifacts (they are not committed). `bash verify/verify.sh` must fail (non-zero) if any theorem does not close; the planned `verifyKey` Gradle task does not exist.
- Commit after every task.
- Pivot ordering invariant is **non-increasing** (`pivots[i] >= pivots[i+1]`), never strict, because duplicate keys make equal adjacent pivots possible.

## Review Focus

Input classes the spec implies but the happy path does not exercise; each is pinned by a test in the owning task:

1. **Duplicate keys / all elements equal** — pop must terminate and return a valid minimum; the partition tie rule (`B[j] < p || (j > pidx && B[j] <= p)`) is what makes `m == 0 ⇒ pivot is min` true. → Task 3 unit tests, Task 6 partition contract, Task 8/9 pop proofs.
2. **Degenerate insertion orders** (ascending and descending runs) — deep pivot chains and huge bottom buckets must not break correctness (binary search with non-increasing pivots; partition is order-independent). → Task 4 stress tests, Task 7 classify proof.
3. **Integer extremes** (`Integer.MIN_VALUE`, `Integer.MAX_VALUE`, `0`) — min is always returned; no overflow in comparisons; LCG math is `long` (overflow intended). → Task 3 unit tests.
4. **`pop()` on empty heap** — contractually excluded (`requires 0 < size_`); the implementation throws `IllegalArgumentException` (see Task 3 Step 2 note), and tests assert it. → Task 3 unit tests.
5. **Capacity growth** — pushing past initial bucket/array capacities and popping down to empty then reusing must work and must not disturb the multiset. → Task 4 stress tests, Task 7 growth-helper proofs.

---

### Task 1: Gradle project skeleton

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`
- Create: `src/test/java/edu/kit/quickheap/SmokeTest.java` (placeholder, one trivial test)

**Interfaces:**
- Consumes: nothing.
- Produces: a Gradle build (`./gradlew test`) that later tasks build on. Kotlin DSL, `java` plugin, `mavenCentral()`, `org.junit.jupiter:junit-jupiter:5.10.2`, `useJUnitPlatform()`, toolchain `JavaLanguageVersion.of(21)`, `options.release.set(11)` for main, group `edu.kit`, archivesName `quickheap`.

- [x] **Step 1: Write the skeleton files and a place-holder smoke test**

`build.gradle.kts` — plugins `java`; repositories `mavenCentral()`; dependencies `testImplementation(platform("org.junit.jupiter:junit-jupiter:5.10.2"))` and `testImplementation("org.junit.jupiter:junit-jupiter-api")`, `testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine")`; `tasks.test { useJUnitPlatform() }`; `java { toolchain { languageVersion.set(JavaLanguageVersion.of(21)) } }` and `tasks.compileJava { options.release.set(11) }`; `group = "edu.kit"; version = "0.1.0"; archivesName.set("quickheap")`.

`SmokeTest.java`:
```java
class SmokeTest {
    @Test void junitWorks() { assertTrue(true); }
}
```

- [x] **Step 2: Generate the wrapper and run the smoke test**

Run: `gradle wrapper --gradle-version 8.10 && ./gradlew test -q`
Expected: build succeeds, `1 test` passes. (`gradle` is installed via sdkman; the wrapper is committed so later runs are hermetic.)

- [x] **Step 3: Commit**

```bash
git add settings.gradle.kts build.gradle.kts gradle.properties gradle/ gradlew gradlew.bat src/test/java
git commit -m "chore: Gradle skeleton (Kotlin DSL, JUnit 5, JDK 21 toolchain)"
```

---

### Task 2: KeY toolchain spike + verification scaffold

**Files:**
- Create: `verify/README.md`, `verify/quickheap.key`, `verify/verify.sh`, `verify/Makefile`, `verify/proofs/.gitkeep`, `verify/scripts/.gitkeep`, `.gitignore` already ignores `verify/tools/`
- Create: `src/main/java/edu/kit/quickheap/Keyspike.java` — a throwaway trivial class used only to validate the pipeline (deleted at the end of this task)

**Interfaces:**
- Consumes: Task 1 build (compiled classes).
- Produces: the pinned KeY version + the headless proof workflow every later verification task uses. Decide and record in `verify/README.md`: (a) which KeY release is pinned, (b) the exact headless invocation that loads `verify/quickheap.key`, runs the strategy on a named obligation, and reports closed/unclosed with exit code, (c) how to re-run all proofs (`make check` / `verify.sh`).

- [x] **Step 1: Download a pinned KeY release**

KeY releases: `https://github.com/KeYProject/key/releases`. Latest stable `KeY-3.0.0` (2026, Java 21) is the first choice; `KeY-2.12.3` is the battle-tested fallback if 3.0.0's JML parser or CLI misbehaves. Download the release's binary zip (assets named like `key-<version>-external.zip` / `key-<version>.zip`) into `verify/tools/key-<version>` (git-ignored). Record the exact version string and asset used in `verify/README.md`. Run `java -jar <key.jar> --help` (or the distribution's `key`/`key.ui` launcher) and capture the command-line reference into `verify/README.md`; note the flags for: load file, proof file, batch/auto-prove, strategy options, running without GUI.

- [x] **Step 2: Create a minimal load file and prove a trivial contract headlessly**

Model `verify/quickheap.key` on the official verification-project-template's `project.key` (https://github.com/KeYProject/verification-project-template) and on `.key` examples shipped inside the KeY distribution. It must declare `\javaSource "src/main/java"` (or point at the compiled classes), the `\classPath` to `build/classes/java/main`, and load a specific proof obligation. Write the throwaway `Keyspike.java`:
```java
/*@ public normal_behavior
  @  ensures \result == 42;   @*/
public int answer() { return 42; }
```
Run the headless prover: load the obligation from the `.key` file, run the strategy, assert the proof closes. Expected: proof closed with exit code 0. If the primary CLI cannot do batch proof search, install/use the `ci-tool` used by the verification-project-template (`make check` in that repo invokes it) and validate replay via `verify.sh` instead — but at minimum one theorem must close headlessly end-to-end.

- [x] **Step 3: Delete `Keyspike.java`; wire `verify.sh` and the Makefile**

`verify.sh`: (1) compile `src/main/java` (via `./gradlew classes`), (2) run the Task 2 proven batch/replay command over `verify/proofs`, (3) exit non-zero unless every obligation closed. `Makefile`: `run` (GUI) and `check` (`verify.sh`). Commit.

- [x] **Step 4: Commit**

```bash
git add verify/ src/main/java/edu/kit/quickheap/Keyspike.java
git commit -m "chore: KeY spike — pinned <version>, headless load-file workflow proven end-to-end"
```
(Keyspike.java is deleted in Step 3, so only its removal is staged in practice.)

**Workflow as built (ground truth from Task 2, refined Tasks 5–7):** KeY `3.0.0` exe jar pinned at `verify/tools/key-3.0.0/`. Load file `verify/quickheap.key` is exactly:
```
\javaSource "../src/main/java";
\chooseContract
```
(`\settings` blocks are rejected by the parser; proof settings default to the shipped choices incl. `intRules:arithmeticSemanticsIgnoringOF`.) KeY has **no name-based obligation selection**: `\proofObligation "<name>"` requires a serialized PO *file*, so selection is positional — `echo <idx> | java -jar key.jar --auto --timeout=<ms> verify/quickheap.key` proves the contract at ordinal `<idx>` of the "Available Contracts" listing and writes `verify/quickheap.auto.0.proof` iff closed (exit 0; an unprovable goal exits 1 and writes nothing — verified empirically with a false contract). The listing order is hash-based and **reshuffles when JML changes** (adding `partition` reordered the others), though stable per source-state. `verify.sh` therefore re-checks each run that `idx -> Method:` matches `verify/contracts.list`, and aborts the theorem if drifted. Freshly re-prove every theorem per run — replay of committed `.proof` files is *not* the gate.

> **Superseded 2026-11-21.** The workflow above (KeY 3.0.0 via `verify/quickheap.key`, positional
> stdin selection) is historical. The gate now uses `verify/tools/key-cli/key-cli.jar` (KeY
> 3.1.0-dev), `verify/project.key`, selection by canonical contract name from
> `verify/contracts.list`, and `bash verify/verify.sh`. `verify/quickheap.key` is a legacy stub and
> `verify/Makefile` now just wraps `verify.sh`; see `verify/README.md` and `README.md`.

---

### Task 3: QuickHeap core implementation (behaviour) + unit & structural tests

**Files:**
- Create: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Create: `src/test/java/edu/kit/quickheap/QuickHeapTest.java`, `src/test/java/edu/kit/quickheap/QuickHeapStructureTest.java`

**Interfaces:**
- Consumes: Task 1 build. Field layout below is the *public contract of this task*; every later JML task annotates these exact fields/methods.
- Produces:
```java
public final class QuickHeap {
    // package-private state (tests + KeY share it; no accessors beyond these methods)
    int[] bucketData;      // flat arena (see spec §4 / 2026-11-15 ruling; all stores are primitive int)
    int[] bucketStart;     // bucket b's region starts at bucketStart[b]
    int[] bucketCap;       // bucket b's region capacity (lens[b] <= bucketCap[b])
    int[] lens;  int nb;  int[] pivots;  int np;  int size_;  long state;

    public QuickHeap();                          // seed 0x9E3779B97F4A7C15L
    public QuickHeap(long seed);                 // state = seed
    public int size();                           // exact count of elements
    public boolean isEmpty();
    public void push(int x);
    public int pop();                            // throws IllegalArgumentException iff empty (see Step 2 note)
    boolean isHealthy();                         // package-private: full structural check
    // private helpers (contracts added in Tasks 5-9):
    // private int classify(int x); private int randomIndex(int len);
    // private void appendToBucket(int b, int x);
    // private int partition(int[] b, int len, int pidx, int[] moved);
    // private void growBucket(int b); private void ensureBucketCapacity(); private void ensurePivotCapacity();
}
```

- [x] **Step 1: Write failing unit tests first (Review Focus 1, 3, 4 — duplicates, extremes, empty-pop)**

In `QuickHeapTest.java` (JUnit 5):
```java
@Test void emptyAfterConstruction()               // size()==0, isEmpty()
@Test void pushThenPopReturnsIt()                 // push(7); pop()==7; isEmpty()
@Test void popReturnsMinimumOfPushedValues()      // push(3,1,2) -> pop()==1, then 2, then 3
@Test void minValueIsReturnedFirst()              // push(MIN_VALUE, MAX_VALUE, 0) -> MIN_VALUE first
@Test void duplicateValuesFine()                  // push(5,5,5) -> three pops all 5 (Review Focus 1)
@Test void allEqualBucketTerminates()             // push(7)^10000 then pop until empty (Review Focus 1)
@Test void descendingPushes()                     // push 10000..1 -> pops 1..10000 (Review Focus 2)
@Test void ascendingPushes()                      // push 1..10000 -> pops 1..10000 (Review Focus 2)
@Test void popOnEmptyThrows()                     // assertThrows(IllegalArgumentException, ...) (Review Focus 4)
@Test void interleavedPushPopKeepsOrder()         // push/pop mixture vs expected sorted queue
```
Expected: fail with `cannot find symbol: class QuickHeap` (compilation failure counts as red).

- [x] **Step 2: Implement `QuickHeap.java`**

Layout and operations per spec §4–§5, with these exact semantics:

- `bucketData` is a flat arena with `bucketStart`/`bucketCap`/`lens` bookkeeping (2026-11-15 ruling); `nb == np + 1`; `size_ == Σ lens[b]`; every `b < nb`: `0 <= lens[b] <= bucketCap[b]` and `bucketStart[b] + bucketCap[b] <= bucketData.length`, neighbouring regions separated.
- `classify(int x)`: first index `i` with `pivots[i] <= x`; `np` if none. One binary-search loop.
- `appendToBucket(int b, int x)`: if `lens[b] == bucketCap[b]`, call `growBucketArray(b)` (rebuild the arena, target bucket capacity doubled, live elements re-laid out); then append `x`, `lens[b]++`, `size_++`.
- `partition(int[] b, int len, int pidx, int[] moved)`: exactly the scan from spec §5.3 (kept-compaction with write head `k` into `b`, moved into `moved` with head `m`; move condition `b[j] < p || (j > pidx && b[j] <= p)`, `p` snapshotted before writing). Returns `k`; the caller derives `m = len - k`.
- `pop()`: spec §5.2 exactly, including the **early-exit branch**: `if (m == 0) { compact out element `pidx` by shifting left; `lens[nb-1]--`; `size_--`; return p; }` — and the natural exit `lens[nb-1] == 1` → remove bottom bucket + its pivot (`nb--`, `np--`), `size_--`, return the element. Prepend `if (size_ == 0) throw new IllegalArgumentException("empty");` — **not** `IllegalStateException` (not in KeY 3.0's JavaRedux; switched in Task 5). New `bucketData`/`lens` slots and `pivots` slots are made by growing those arrays when `nb`/`np` hit capacity. When the split branch moves elements, the kept prefix shrinks to `lens = kept` and the moved elements take the vacated tail of the old bottom region as the new bottom region (no arena realloc).
- `randomIndex(int len)`: LCG step on `state` (`state = state * 6364136223846793005L + 1442695040888963407L`), then `int r = (int) (state >>> 33); return r % len;` (guarantees `0 <= result < len`).
- **Array-creation forms (KeY 3.0 converter quirk, discovered Task 5):** ragged `new int[n][]` and inline initializers (`new int[][] { ... }`) crash KeY's JP2KeYConverter. The flat arena uses only primitive `int` stores (`bucketData[i] = x`), so no `arrayStoreValid` reference-store WD goals arise — this superseded the earlier `int[][]` layout (2026-11-15 ruling). With single-level arrays, `assignable` clauses are exact (`f`, `f[i]`, `f[*]`); the former nested-star-locset workaround is obsolete and no method needs `\everything` (2026-11-15 frame-precision pass).
- `isHealthy()`: loop over buckets asserting: `nb == np + 1`; every `i < np`: `pivots[i] >= pivots[i+1]`; every bucket `b` has `0 <= lens[b] <= bucketCap[b]` and `bucketStart[b] + bucketCap[b] <= bucketData.length`, with neighbouring regions separated; every element `bucketData[bucketStart[b]+j]` of bucket `b` satisfies `b < np ==> el >= pivots[b]` and `b > 0 ==> el <= pivots[b-1]`; `size_ == Σ lens[b]`; every non-bottom bucket non-empty.

- [x] **Step 3: Run unit tests**

Run: `./gradlew test -q`
Expected: all tests green (this step also implicitly passes the structural tests from Step 4's skeleton once written; keep Step 4 within the same commit if convenient).

- [x] **Step 4: Structural test — `isHealthy` after every mutation**

`QuickHeapStructureTest.java`: run a seeded pseudo-random workload (own mini-RNG or `java.util.Random` — tests may use anything), after **each** `push`/`pop` assert `assertTrue(h.isHealthy())` and assert `h.size()` matches the number of live elements tracked by the test. Include duplicates and extreme values in the workload. Expected: green.

- [x] **Step 5: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeap.java src/test/java/edu/kit/quickheap/
git commit -m "feat: QuickHeap core (scalar SimdQuickHeap) with structural health check"
```

---

### Task 4: Extensive differential, determinism, and stress tests

**Files:**
- Create: `src/test/java/edu/kit/quickheap/QuickHeapDifferentialTest.java`, `src/test/java/edu/kit/quickheap/QuickHeapDeterminismTest.java`, `src/test/java/edu/kit/quickheap/QuickHeapStressTest.java`

**Interfaces:**
- Consumes: `QuickHeap` from Task 3 (public API `push(int)`, `pop()`, `size()`, `isEmpty()`, ctors with seed).
- Produces: the "extensive test cases" requirement of the spec — randomized differential testing versus `java.util.PriorityQueue<Integer>`, determinism, and degenerate/stress workloads. No new production code.

- [x] **Step 1: Differential test vs `java.util.PriorityQueue`**

`QuickHeapDifferentialTest.java`: for seeds `0..49`, run `steps = 50_000` operations with value domain sized `maxVal` (sweep `{10, 1000, Integer.MAX_VALUE}`): each step with probability 2/3 pushes a random value (with duplication bias: 1/3 of pushes reuse a value from a small hot set), otherwise pops both structures and asserts `pop() == pq.poll()`. Ops array alignment: on empty, only push. After the run, drain both and assert equality of every subsequent pop. Expected: green for all 50 seeds.

- [x] **Step 2: Determinism test (same seed ⇒ same pop sequence)**

`QuickHeapDeterminismTest.java`: two heaps with the same seed, identical interleaved push/pop workloads (100k ops, duplicated values); assert the full pop sequences are identical. Also assert a *different* seed gives a different pop sequence with high probability (small assertion tolerance: at least one difference in the first 1000 pops when the workload is adversarial-ish; if flaky, assert sequences are equal and drop the inequality check — determinism is the point, not correlation).

- [x] **Step 3: Stress / degenerate workloads (Review Focus 2 & 5)**

`QuickHeapStressTest.java`:
- sorted ascending push of 1e6 values then pop all = ascending order;
- sorted descending push of 1e6 values then pop all = ascending order (deepest pivot chains);
- sawtooth and random-walk workloads (monotone-ish), 1e6 ops total, all pops compare against sorted reference;
- growth churn: repeatedly fill to 100k, drain to 0, refill (bucket/array reuse and growth) — assert correctness each cycle;
- 1e6 pushes of a single value (maximally degenerate duplicates) — pops all return that value (Review Focus 1).

Expected: green (keep runs under ~30s total with sensible sizes as above).

- [x] **Step 4: Commit**

```bash
git add src/test/java/edu/kit/quickheap/
git commit -m "test: differential vs PriorityQueue, determinism, degenerate stress"
```

---

### Task 5: JML suite 1 — invariant, constructors, size/isEmpty, randomIndex (theorems T5, T6, T1)

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java` (add JML annotations only; logic unchanged)
- Create: `verify/proofs/invariant-and-basics.proof` (+ `.script` if interactive steps were needed), `verify/quickheap.key` updated to list this obligation

**Interfaces:**
- Consumes: Task 3 fields; Task 2 proof workflow.
- Produces: the JML\* class invariant and the first closed proofs. All later JML tasks extend this file. Comprehension form for the multiset is fixed here and reused verbatim in Tasks 7–9:

```
countAll(v) ≡ (\sum int b; 0 <= b && b < nb;
                 (\sum int i; 0 <= i && i < lens[b]; (bucketData[b][i] == v ? 1 : 0)))
```

- [x] **Step 1: Write the class invariant (JML\*), exactly as follows**

```java
/*@ public invariant
  @   bucketData != null && lens != null && pivots != null
  @   && 0 <= np && nb == np + 1
  @   && bucketData.length >= nb && lens.length >= nb && pivots.length >= np
  @   && (\forall int b; 0 <= b && b < nb;
  @        bucketData[b] != null && 0 <= lens[b] && lens[b] <= bucketData[b].length)
  @   && (\forall int i; 0 <= i && i + 1 < np; pivots[i] >= pivots[i+1])
  @   && (\forall int b, j; 0 <= b && b < nb && 0 <= j && j < lens[b];
  @        (b < np ==> pivots[b] <= bucketData[b][j])
  @        && (0 < b ==> bucketData[b][j] <= pivots[b-1]))
  @   && size_ == (\sum int b; 0 <= b && b < nb; lens[b])
  @   && (\forall int b; 0 <= b && b + 1 < nb; 1 <= lens[b])
  @   && (size_ == 0 <==> (nb == 1 && lens[0] == 0));
  @*/
```
(If KeY's comprehension rejects a two-variable `\forall`, split into nested `\forall int b; …; (\forall int j; …; …)`.)

- [x] **Step 2: Contracts for constructors, `size`, `isEmpty`**

```java
/*@ public normal_behavior
  @  ensures nb == 1 && np == 0 && size_ == 0 && isHealthy-ish minimal well-formedness;
  @*/                                            // constructors
/*@ public normal_behavior
  @  ensures \result == size_;              @*/  // size()
/*@ public normal_behavior
  @  ensures \result == (size_ == 0);       @*/  // isEmpty()
```
`randomIndex`:
```java
/*@ private normal_behavior
  @  requires 1 <= len;
  @  ensures 0 <= \result && \result < len;
  @*/                                          // randomIndex(int len)
```

- [x] **Step 3: Prove and iterate until closed**

Run via the Task 2 workflow: load `verify/quickheap.key`, prove the constructors/size/isEmpty/randomIndex obligations. Expected iterations: close constructor + size/isEmpty automatically; `randomIndex` may need a small arithmetic lemma (unsigned shift non-negativity and int-cast range: prove `0 <= (long)(state >>> 33)`, cast safety, `0 <= s % len && s % len < len`). Add any helper lemma as a private static method with a contract, or a one-node proof script, both committed. All proofs must close.

- [x] **Step 4: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeap.java verify/
git commit -m "verify: JML invariant + ctor/size/isEmpty/randomIndex proofs (T5/T6/T1) closed"
```
Add a short table row per closed theorem in `verify/README.md`.

---

### Task 6: JML contract + proof for `partition` (theorem T2)

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Create: `verify/proofs/partition.proof` (+ script if needed); update `verify/quickheap.key`

**Interfaces:**
- Consumes: Task 3 `partition(int[] b, int len, int pidx, int[] moved)`; Task 2 workflow; the `countAll(v)` comprehension pattern from Task 5.
- Produces: a closed proof that `partition` satisfies the contract below — the load-bearing lemma for `pop` (Tasks 8–9).

- [x] **Step 1: Write the `partition` contract exactly as follows**

Let `P = \old(b[pidx])` and `m = len - \result`. (Comments note `m`; JML expresses it as `len - \result`.)
```java
/*@ private normal_behavior
  @  requires 1 < len && len <= b.length && len <= moved.length
  @        && 0 <= pidx && pidx < len;
  @  assignable b[*], moved[*];
  @  ensures 1 <= \result && \result <= len;                                         // pivot always kept
  @  ensures (\forall int j; 0 <= j && j < \result; b[j] >= \old(b[pidx]));          // kept: all >= pivot
  @  ensures (\forall int j; 0 <= j && j < len - \result; moved[j] <= \old(b[pidx])); // moved: all <= pivot
  @  ensures (\forall int v;
  @      (\sum int j; 0 <= j && j < \result; (b[j] == v ? 1 : 0))
  @    + (\sum int j; 0 <= j && j < len - \result; (moved[j] == v ? 1 : 0))
  @    == (\sum int j; 0 <= j && j < len; (\old(b[j]) == v ? 1 : 0)));                // multiset preserved
  @  ensures (\forall int j; 0 <= j && j < len; \old(b[j]) < \old(b[pidx]))
  @           ==> \result < len;                                                     // contrapositive of m==0 => all >= pivot
  @*/
private int partition(int[] b, int len, int pidx, int[] moved)
```
**Corrections applied during execution (do not revert):** the planned block `(\forall int j; \old(b[j]) >= \old(b[pidx])) ==> \result == len` is **false with duplicate keys** (an equal key stored after `pidx` moves), so the proved clause is the contrapositive `\old(b[j]) < \old(b[pidx]) ==> \result < len`. Add the `1 <= \result` clause: it makes pop's `decreases lens[nb-1]` strictly decrease (`movedLen = len - kept <= len - 1`) — see Task 8. Mark `partition` `@helper` (it mutates its array arguments; it cannot carry heap-invariant preservation itself). `\old` inside loop invariants is unsupported — snapshot the pre-state into a local `int[] orig` at method entry (copy loop with its own mini-invariant) and quantify invariants against `orig`.

- [x] **Step 2: Scan-loop invariants**

The scan is `while (j < len)`. Loop invariant must carry: `0 <= j && j <= len`, write heads `k <= j`, `m <= j`; `k + m == j`; every kept element written so far is `>= P`; every moved element so far is `<= P`; the multiset equation restricted to the processed prefix `[0..j)`: kept-prefix ⊕ moved-prefix == original `[0..j)` (same `\sum` shape as the postcondition, with `\old` snapshots of the *pre-method* array — snapshot the whole original array into a local final `int[] orig` copy at method entry, or use `\old(b[...])` with KeY's `\old` in loop invariants relative to loop entry; choose whichever KeY's `\old` semantics support and note it in a comment). `decreases len - j`.

- [x] **Step 3: Prove and iterate until closed**

Expected: the kept/moved monotonicity proofs close quickly; the multiset equality is the delicate part (sum-splitting at each element). If the monolithic postcondition is too heavy for the loop invariant, strengthen the invariant to the prefix-equality above and add a final sum-splitting step via a small proof script. A closed proof of the FULL contract (including the multiset clause) is the acceptance criterion for this task — do not weaken the contract.

- [x] **Step 4: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeap.java verify/
git commit -m "verify: partition contract incl. multiset preservation (T2) closed"
```

---

### Task 7: JML contract + proof for `push` (theorem T3)

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Create: `verify/proofs/push.proof` (+ script); update `verify/quickheap.key`

**Interfaces:**
- Consumes: `classify`, `appendToBucket`, growth helpers from Task 3; `countAll(v)` pattern (Task 5); Task 6 proof style.
- Produces: a closed proof that `push` preserves the invariant, shifts the multiset by exactly `x`, and tracks `size_`.

- [x] **Step 1: Contracts for the helper chain**

`classify(int x)`:
```java
/*@ private normal_behavior
  @  ensures 0 <= \result && \result <= np;
  @  ensures (\result == np) ==> (\forall int i; 0 <= i && i < np; pivots[i] > x);
  @  ensures (\result < np)  ==> pivots[\result] <= x
  @      && (\forall int i; 0 <= i && i < \result; pivots[i] > x);
  @*/
```
`growBucket(int b)` / `ensureBucketCapacity()` / `ensurePivotCapacity()`: copy-loop contracts (`ensures (\forall …; new[i] == old[i])` and `length` ≥ required); the copy loops get prefix invariants.
`appendToBucket(int b, int x)`:
```java
/*@ private normal_behavior
  @  requires 0 <= b && b < nb
  @     && (b < np ==> pivots[b] <= x) && (0 < b ==> x <= pivots[b-1]);
  @  ensures lens[b] == \old(lens[b]) + 1 && size_ == \old(size_) + 1;
  @  ensures bucketData[b][lens[b]-1] == x;
  @  ensures (\forall int j; 0 <= j && j < \old(lens[b]); bucketData[b][j] == \old(bucketData[b][j]));
  @  ensures (\forall int v; countAll(v) == \old(countAll(v)) + (v == x ? 1 : 0));
  @  ensures (\forall int b2; 0 <= b2 && b2 < nb && b2 != b; lens[b2] == \old(lens[b2]));
  @*/
```
(Express `countAll` inline via the comprehension; cannot call a method — it's a term.)

`push(int x)`:
```java
/*@ public normal_behavior
  @  assignable \everything;                        // see note below
  @  ensures size_ == \old(size_) + 1;
  @  ensures (\forall int v; countAll(v) == \old(countAll(v)) + (v == x ? 1 : 0));
  @*/
```
(The class invariant preservation is automatic in KeY's operation contracts, composed per call.)

**Frames as built (correction to the plan draft):** the planned `assignable bucketData[*][*]` NPEs the JML translator (Task 5) and `push` cannot even name its target bucket (it is `classify`'s result), so `push` uses `assignable \everything`. `appendToBucket` uses the precise `assignable size_, lens[*], bucketData[b], bucketData[b][*];` (`bucketData[b][*]` — one concrete outer index, starred inner — parses fine; only nested-star NPEs). The plan's third `push` ensure ("new element lands in exactly one bucket") is unexpressible (cannot name `classify`'s result) and is omitted — implied by the multiset shift + invariant. All Task 7 theorems (`classify`, `appendToBucket`, `growBucketArray`, `growBucketCapacity`, `growPivotCapacity`, `push`) closed with zero manual interaction; the strategy handles the `\sum`-splitting in the per-value multiset clauses automatically.

- [x] **Step 2: Prove and iterate until closed**

Binary-search loop invariant: maintain the invariant split `(\forall i < lo: pivots[i] > x)` and `(\forall i ≥ hi: pivots[i] <= x)` (with `hi` exclusive semantics per implementation), `0 <= lo && lo <= hi && hi <= np`, and `decreases hi - lo`. The `classify` postcondition plus the chain invariant gives the `appendToBucket` precondition. The multiset shift of `push` composes from `classify` (bucket chosen by the search bounds) and `appendToBucket` (per-bucket shift) — expect sum-splitting work similar to Task 6. All three helper proofs plus `push` must close.

- [x] **Step 3: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeap.java verify/
git commit -m "verify: push contract incl. multiset shift (T3) closed"
```

---

### Task 8: JML contract + proof for `pop` — part I: termination, size, invariant (theorem T4a)

> **Status (2026-12-14): contract implemented, proof open.** `pop()` and its `drainBottom()`
> helper exist with contracts and are in `verify/contracts.list`; both report open under
> `KEY_RESULT`. `pop()`'s only ensures is `size_ == \old(size_) - 1`. The steps below are the
> original unchecked proof checklist; the contract/factoring work was done, the proof was not.

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Create: `verify/proofs/pop-structure.proof` (+ script); update `verify/quickheap.key`

**Interfaces:**
- Consumes: Task 6 `partition` contract (T2) and Task 5 invariant; `randomIndex` contract (T1).
- Produces: a closed proof of the *structural half* of `pop`'s contract (below); Tasks 9 completes the result correctness. Keep the contract clause this task proves as a subset — later task may extend ensures, not change proven facts.

```java
/*@ public normal_behavior
  @  requires 0 < size_;
  @  assignable \everything;                 // see pre-flight note: nested-star locsets NPE
  @  ensures size_ == \old(size_) - 1;   // nb/np stay consistent: nb == np+1 is
  @*/                                    // maintained by the class invariant on both exit paths
```

**Pre-flight notes (ground truth from Tasks 5–7 — apply before proving):**
1. `assignable bucketData[*][*]` NPEs Kely's JML translator (Task 5 ruling); use `\everything` for `pop` (KeY's modular invariant composition recovers the needed "unchanged" facts from the helper contracts; all mutating helpers already carry explicit ensures).
2. The planned loop invariant `\forall v: countAll(v) == \old(countAll(v))` is **invalid JML** — `\old` is not supported inside loop invariants. Two workable encodings, smallest first: (a) **factor the partition-while-loop into an `@helper` method** (e.g. `int drainBottom()` run while `lens[nb-1] > 1`) whose *contract* uses `\old` normally and whose loop invariant carries the multiset picture against a plain runtime variable; or (b) snapshot the entire heap into a flat `int[]` at pop entry and state countAll-invariance against that snapshot. Free-standing `while` loops in `pop` cannot directly use `\old`-based multiset invariants — plan the helper factoring.
3. Termination measure: T2 guarantees `1 <= \result` (pivot always kept), so the new moved-bucket size `len - kept <= len - 1` is strictly smaller than the bottom bucket it replaced; `decreases lens[nb-1]` is therefore well-founded. The `movedLen == 0` branch returns immediately. `nb == np + 1` stays invariant on both exits (new bucket+pivot pushed as a pair; dropped as a pair).

- [ ] **Step 1: Structure the pop proof**

The pop loop's invariant: the FULL class invariant (chain, ordering, indexing) plus `decreases lens[nb-1]`, plus multiset preservation of the loop corpus per pre-flight note 2 (helper-factored or snapshot-based), plus `size_` unchanged by the loop body. Show with T2's contract that each successful partition keeps `m <= len - 1` (the pivot stays in the kept bucket), so the new bottom bucket is strictly smaller; the `m == 0` branch returns immediately — therefore the loop terminates and `lens[nb-1]` is a valid decrease.

- [ ] **Step 2: Cell-array growth inside pop**

`growBucketCapacity`/`growPivotCapacity` calls inside the loop reuse the Task 7 helper proofs. Verify the early-exit compaction loop (shift-left by one at `pidx`) with the invariant: prefix `[0..pidx)` unchanged, suffix shifted, `decreases len - j`.

- [ ] **Step 3: Prove and iterate until closed**

Expect the hottest spots to be (a) re-establishing the chain invariant after partition — split the `\forall` at bucket `nb-1` and use T2's kept/moved bounds and the multiset clause, (b) invariant re-establishment at the `nb--/np--` natural exit (old bottom bucket removal keeps `nb == np + 1`). Iterate with strengthened helper contracts or small proof scripts if needed, but keep proofs in the committed set.

- [ ] **Step 4: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeap.java verify/
git commit -m "verify: pop structural contract — termination, size, invariant (T4a) closed"
```

---

### Task 9: JML contract + proof for `pop` — part II: result correctness (theorem T4b)

> **Status (2026-12-14): not implemented.** The full `pop` contract below (global minimum,
> presence, multiset shift) is not in the source; `pop()` only ensures `size_ == \old(size_) - 1`,
> and that proof is open. Treat the clauses below as the remaining specification work.

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Create: `verify/proofs/pop-correctness.proof` (+ script); update `verify/quickheap.key`

**Interfaces:**
- Consumes: T4a (Task 8) closed structural contract, T2, T1, Task 5 invariant.
- Produces: the FULL `pop` contract (complete T4), with both result clauses added to the Task 8 ensures:

```java
/*@ public normal_behavior
  @  requires 0 < size_;
  @  ensures size_ == \old(size_) - 1;
  @  ensures (\forall int b; 0 <= b && b < \old(nb);
  @           (\forall int j; 0 <= j && j < \old(lens[b]);
  @            \result <= \old(bucketData[b][j])));                  // result is a global minimum in pre-state
  @  ensures (\exists int b; 0 <= b && b < \old(nb);
  @           (\exists int j; 0 <= j && j < \old(lens[b]);
  @            \result == \old(bucketData[b][j])));                  // result was present in pre-state
  @  ensures (\forall int v; countAll(v) == \old(countAll(v)) - (\result == v ? 1 : 0)); // exactly one occurrence removed
  @*/
```
**Syntax note:** use *nested* `\forall int b; (... (\forall int j; ...))` / `\exists` (comma-bound variables are unreliable in KeY 3.0's JML parser — Task 5 ruling; nested form is proven to parse). `\old` of fields/terms is fine in `ensures`. The `\exists`-present clause is discharged per exit path from the index bounds of the taken path in pre-state.

- [ ] **Step 1: Prove the min/removal results for the two exit paths**

- Early exit (`movedLen == 0`, i.e. `\result == len`): T2's kept-clause gives every post-partition bottom element `>= P`; since nothing moved, every pre-partition bottom element `>= P` too — `P` is a minimum of the bottom bucket; the chain invariant + non-increasing pivots give that every element in every higher bucket is `>= pivots[np-1] >= P` (pivots non-increasing: `pivots[i] >= pivots[np-1]` for `i < np`; bottom elements `<= pivots[np-1]`, so `P <= pivots[np-1]`). Hence `P` is the global minimum; it was present (it was `bucketData[nb-1][pidx]`); its removal shifts the count by exactly 1 (compaction loop's multiset invariant: `b[0..len-2] == old-b-minus-old-b[pidx]`).
- Natural exit: `lens[nb-1] == 1`; the sole element `x` is `<= pivots[np-1]` by the chain and the higher buckets all `>=` it by the same argument as above. Dropping bucket + pivot removes exactly that one occurrence (counts over remaining buckets unchanged).

- [ ] **Step 2: Prove and iterate until closed**

The `\exists`-present clause is immediate from the path being taken (index bounds in pre-state). The global-min clause is a two-split `\forall` over buckets `b < old nb` using the chain invariant and termination facts from T4a. Expect the count-shift clause to be the last to close; prove it from the compaction-loop invariant (early exit) and from "only the removed one-element bucket disappears, no other bucket changes" (natural exit). If the monolithic quantifier is too heavy, factor the "min" argument into a small `/*@ model boolean ... */` helper or a lemma proof script — but the ensures clauses above must stay as stated.

- [ ] **Step 3: Full replay + green card**

Run: `./gradlew test -q && bash verify/verify.sh`
Expected: all JUnit tests pass; every committed proof (T1–T6 + H1–H3 helper chain) freshly re-closes; exit code 0.

- [ ] **Step 4: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeap.java verify/
git commit -m "verify: pop full functional correctness — global min, removal, multiset shift (T4) closed"
```

---

### Task 10: Reference heap, benchmarks, docs, verification wiring

> **Status (2026-12-14): not implemented / out of scope.** None of the artifacts below exist:
> `src/main/java/edu/kit/quickheap/IntHeap.java`, `.../bench/Bench.java`, `results/`, or a
> `verifyKey` Gradle task. `build.gradle.kts` has only the `java` plugin and tests; verification is
> run directly via `bash verify/verify.sh`. The steps below are a historical proposal, not a
> current work item.

**Files:**
- Create: `src/main/java/edu/kit/quickheap/IntHeap.java` (array binary min-heap reference), `src/main/java/edu/kit/quickheap/bench/Bench.java`
- Modify: `build.gradle.kts` (add `verifyKey` task + `application`/exec support), `README.md`, `verify/README.md`
- Create: `results/benchmark-summary.md` (numbers, informational)

**Interfaces:**
- Consumes: `QuickHeap` (Task 3 API) and all proofs (Tasks 5–9).
- Produces: benchmark evidence and documentation; the repo's final verification entry point.

- [ ] **Step 1: `IntHeap` reference binary heap**

`src/main/java/edu/kit/quickheap/IntHeap.java` — implicit binary min-heap over `int[]` with `push`/`pop`/`size`/`isEmpty` and geometric growth. Unit-test it briefly inside `QuickHeapTest` (or its own `IntHeapTest.java`) with a differential mini-check against `PriorityQueue`. Intended as the performance baseline only — no JML required.

- [ ] **Step 2: Benchmark harness `Bench.java`**

Run the three paper-style workloads from spec §10 (HeapSort `push^n;pop^n`, MonotoneWiggle, RandomWiggle) for `n` in `{2^12, 2^16, 2^20}`, measuring mean ns/op for `QuickHeap` vs `IntHeap` vs `java.util.PriorityQueue<Integer>` (few warmups, median of 3 runs), printing a markdown table. In `build.gradle.kts` add `tasks.register<JavaExec>("bench")`. Do NOT wire benchmarks into `test` (keep tests fast/stable).

- [ ] **Step 3: `verifyKey` Gradle task + docs**

`build.gradle.kts`: `tasks.register("verifyKey") { dependsOn("classes"); doLast { exec ./verify/verify.sh } }`. Write the top-level `README.md`: what the structure is, how to build/test (`./gradlew test`), how to re-verify (`./gradlew verifyKey`), the theorem table (intended T1–T6 closed; actual status is 7/14, see the authoritative table in `README.md`), benchmark summary pointer, and a short "why the empty-B′ deviation is sound" note. Complete `verify/README.md` (pinned KeY version, CLI reference, how proofs were produced/replayed). Save `results/benchmark-summary.md`.

- [ ] **Step 4: Full clean run**

Run: `./gradlew clean test -q && ./gradlew verifyKey`
Expected: clean build, all tests green, all proofs replay closed.

- [ ] **Step 5: Commit**

```bash
git add .
git commit -m "feat: benchmark harness, IntHeap reference, README, verifyKey wiring"
```

---

## Self-Review Notes (run by the plan author)

- **Spec coverage:** layout/operations (spec §4–§5) → Task 3; empty-B′ deviation (§6) → Task 3 code + Task 8/9 proofs; randomness + nondeterminism (§7.1/T1) → Tasks 2/5; partition (T2) → Task 6; push (T3) → Task 7; pop (T4) → Tasks 8–9; tests (spec §9) → Tasks 3–4; benchmarks (§10) → Task 10; Gradle + KeY runner (§8, §11) → Tasks 1–2, 10. Invariant correction (non-increasing pivots) already applied to the spec.
- **Step scan:** every step names a file, a command, and an expected result. Verification tasks deliberately say *how* to iterate when KeY does not close, because that is the only reasonable action the implementer can take.
- **Type consistency:** `countAll(v)` is a term (comprehension), never a method call; `partition` returns kept length and `m` is always derived as `len - \result`; `nb == np + 1` everywhere; field names (`bucketData`, `lens`, `nb`, `pivots`, `np`, `size_`, `state`) are identical across all tasks.
- **Review Focus:** each of the five focus lines is owned by a test (Tasks 3–4) and, where it touches proof obligations, by Tasks 6–9.
- **Proportion:** JML contracts and loop invariants are quoted because they are the decisions; method bodies are described in one line each (Task 3) or left to the implementer (Tasks 5–9 add annotations only).

### Execution learnings (Tasks 5–7 — trust these over drafts above)

JML/KeY 3.0.0 ground truth, each verified empirically on this codebase:
- **Selection:** `echo <idx> | java -jar key.jar --auto --timeout=<ms> verify/quickheap.key`; obligation order is hash-based and reshuffles on JML edits (stable per source state). `verify.sh` cross-checks `idx -> Method:` per run (see `verify/contracts.list`, 3 columns) and distrusts drifted indices. An unprovable goal → exit 1, no proof file (sound gate).
- **No `\old` in loop invariants.** Snapshot patterns (`int[] orig` in `partition`) or helper-method factoring are the substitutes.
- **No nested-star locsets** (`bucketData[*][*]`) in `assignable` — NPE. With the flat arena (2026-11-15) single-level locsets (`f`, `f[i]`, `f[*]`) are used everywhere and no method uses `\everything`: `push` is `size_, lens[*], bucketData, bucketData[*], bucketStart, bucketCap`; `pop`/`drainBottom` list the counter/array-reference/content locations they actually touch.
- **Array creation:** `new int[n][0]` preferred; ragged `new int[n][]` and inline initializers crash the converter. No `\settings` block in `.key`.
- **Exceptions:** JavaRedux lacks `IllegalStateException`; use `IllegalArgumentException` for the empty-pop guard.
- **`@helper`:** methods that mutate array arguments (e.g. `partition`) get `@helper`; all other mutating helpers get full contracts (invariant preservation composes modularly per call).
- **`\sum`/nested `\forall`/`\exists`/`\old(\sum)` all parse; nested (not comma-bound) quantifiers parse reliably.**
- **Proofs are cheap:** every theorem so far (T1, T2, T3, T5, T6 + classify/appendToBucket/grow-helper chain) closed under the default strategy with *zero* manual rule application — including `\sum`-colored multiset clauses. If Task 8/9 leaves goals open, strengthen helper contracts or add a script before restructuring the code.
- KeY writes `<obligation>.csv` stats into CWD on closure — gitignored.
