# Static-Core KeY Verification Implementation Plan

> **Stopped at Task 0 (2026-12-14): the static-core spike was a NO-GO.** Tasks 1–9 were not
> started; this plan is not being executed. See
> [`../specs/2026-12-14-static-core-spike-result.md`](../specs/2026-12-14-static-core-spike-result.md).
> The current `main` branch has also moved on (JUnit 6 + JaCoCo + 90 tests); where this plan says
> “22 tests” or “JUnit 5”, read the current main status.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Move the QuickHeap algorithm into static `QuickHeapCore` methods, complete the public contracts (chain + `pop` minimum/present/multiset), and close every contract in `verify/contracts.list` under the honest `key-cli` gate — with no custom trusted taclets in the final gate.

**Architecture:** `QuickHeap` stays the public facade owning the arrays/counters/LCG state and delegating to a package-private `QuickHeapCore` whose static methods take arrays and scalars as parameters. Core contracts are themselves gate rows (under `methodExpansion:modularOnly` the facade proofs otherwise assume the algorithms). A throwaway spike decides feasibility before the refactor.

**Tech Stack:** Java 11 source level (Gradle toolchain JDK 21), JUnit 5, JML, KeY 3.1.0-dev via the committed `verify/tools/key-cli/key-cli.jar`, `verify/verify.sh`.

**Spec:** `docs/superpowers/specs/2026-12-14-static-core-verification-design.md` (approved 2026-12-14). Read it with this plan; it carries the full contract shapes, the approaches, and the decisions.

## Global Constraints

* Verified code: Java 11 language level; no generics, lambdas, enums, library collections, `System.arraycopy`, or `java.util.Random`.
* Public API unchanged: `QuickHeap()`, `QuickHeap(long)`, `push(int)`, `pop()`, `size()`, `isEmpty()`; package-private `isHealthy()` stays for tests.
* All 22 existing JUnit tests stay green; do not weaken them.
* No array slot stores a freshly allocated array reference. Core growth helpers are **pure functions returning fresh arrays**; the facade assigns the fields.
* The core never assigns a new array to a parameter; it mutates array **contents** only.
* Exact frames; no `assignable \everything`.
* Final gate: no custom `userTaclets1` rules. Arithmetic facts come from built-in KeY lemmas or proved helper contracts that are gate rows.
* Canonical budget `KEY_MAX_STEPS=150000` / `KEY_GUARD_S=120` is tried first. A row that cannot fit may use a documented per-row release budget; record both numbers.
* CI runs tests plus the gate non-blocking while the gate is red; flip to blocking only when every row is closed.
* The gate’s authority is `KEY_RESULT status: "closed"`; never treat an open proof or a saved partial proof as verified.
* Worktrees (including the spike): `/home/local/weigl/oc-trees/<unique-name>`, never inside the checkout.

## Review Focus

1. **Duplicate keys / all-equal bottom bucket.** `pop` must return a valid minimum and the partition tie rule (`b[j] < p || (j > pidx && b[j] <= p)`) must keep making progress; pivots are non-increasing, not strict. Owner: Task 4 (`partition` tie test) and Task 7 (`pop` duplicate/multiset test).
2. **Empty heap and last-element pop.** `pop` throws on empty; the empty characterisation (`size_ == 0 ⇔ nb == 1 && lens[0] == 0`) and the dropped-bucket/pivot counters must hold. Owner: Task 7 (facade counter test) and the existing `popOnEmptyThrows`.
3. **Growth and relocation.** Doubling/relocating a bucket must preserve every live element and the chain, including non-bottom buckets, and must not lose the stale-arena tail. Owner: Task 3 (`copiedArena`/`doubled` tests).
4. **Integer extremes and the LCG/shift.** `Integer.MIN_VALUE`/`MAX_VALUE` keys; `state >>> 33` and the `(int)` cast must be in range; pre-grow arithmetic must not overflow. Owner: Task 5 (static `randomIndex` test) and the existing extreme-value tests.
5. **Facade/core equivalence and the drain snapshot.** The facade must delegate exactly (no logic drift), and the `drainBottom` snapshot must count duplicates correctly and remove exactly one occurrence. Owner: Task 7 (snapshot/multiset test) and the existing differential suite.

---

## File Structure

- `src/main/java/edu/kit/quickheap/QuickHeapCore.java` — new; static algorithms and full rep contracts.
- `src/main/java/edu/kit/quickheap/QuickHeap.java` — public facade, fields, constructors, delegation.
- `src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java` — new; pins the static API’s behavior (classify, append, growth, partition, randomIndex, drain).
- `src/test/java/edu/kit/quickheap/*.java` — existing 22 tests; unchanged.
- `verify/contracts.list` — gate rows: historical `QuickHeap` rows plus the new core rows; old rows are replaced when a method moves.
- `verify/project.key` — canonical settings; final version has no custom `\rules` arithmetic layer.
- `verify/verify.sh` — unchanged semantics; use `KEY_LIST` for single-row runs.
- `verify/scripts/<theorem>.pscript` — only if a row needs a per-theorem script.
- `.gitlab-ci.yml` — new; tests + non-blocking gate, later blocking.
- `README.md`, `verify/README.md`, `docs/...` — status of record kept in sync.
- Spike files live only in the throwaway worktree and are never merged.

---

### Task 0: Throwaway static-core spike (go/no-go)

**Files:**
- Create (throwaway worktree only): `/home/local/weigl/oc-trees/quickheap-spike/src/edu/kit/quickheap/SpikeCore.java`
- Create (throwaway): `/home/local/weigl/oc-trees/quickheap-spike/project.key`
- Create (throwaway): `/home/local/weigl/oc-trees/quickheap-spike/RESULT.md`

**Interfaces:**
- Produces: a go/no-go report with the measured behavior of static parameter methods, whole-heap sums, output encodings, and arithmetic without custom taclets. Nothing from this task is merged.

- [ ] **Step 1: Create the throwaway worktree**

```bash
cd /home/local/weigl/quickheap-java
git worktree add /home/local/weigl/oc-trees/quickheap-spike -b spike/static-core
```

- [ ] **Step 2: Write `SpikeCore.java`**

Implement the eight spike items from the design §6.5 with JML contracts:

```java
static int classify(int[] pivots, int np, int x);
static int append(int[] data, int[] start, int[] lens, int b, int x, int size);
static int partition(int[] b, int len, int pidx, int[] moved);
static int writeOut(int[] out, int value);                 // output encoding
static int[] grown(int[] cap, int nb, int b);              // fresh-array return
static int wholeHeapSnapshot(int[] data, int[] start, int[] lens, int nb,
                             int remove, int[] orig);      // tiny whole-heap multiset
static int randomIndex(long state, int len, long[] stateOut);
```

Use the contracts from the design §6.3/§6.5. `wholeHeapSnapshot` uses a prefix loop invariant to
flatten the live elements into `orig`, then a removal loop with its own prefix invariant that proves
the pre/post multiset relation. `randomIndex` proves `0 <= result < len` and the updated state
without any custom taclet.

- [ ] **Step 3: Write the spike load file**

Copy the canonical settings from `verify/project.key`, point `\javaSource` at the spike `src`, and
**omit the `\rules { ... }` block**. End with `\chooseContract`.

- [ ] **Step 4: List and prove every spike contract**

```bash
SPIKE=/home/local/weigl/oc-trees/quickheap-spike
java -Xmx3g -jar /home/local/weigl/quickheap-java/verify/tools/key-cli/key-cli.jar list "$SPIKE/project.key"
java -Xmx3g -jar /home/local/weigl/quickheap-java/verify/tools/key-cli/key-cli.jar prove \
  --choose-contract '<exact core contract name>' --timeout 120000 \
  --print-open-goals --proof "$SPIKE/spike.proof" --save-partial "$SPIKE/project.key"
```

Record for each row: closed/open/timed_out, open-goal count, elapsed, and the **literal** open-goal
shape. Acceptance: no `self.field = null` disjunction; the tiny whole-heap sum and the
`randomIndex` arithmetic close (or the only residue is a clearly identified, closable arithmetic
fact with a concrete plan).

- [ ] **Step 5: Write `RESULT.md` and decide**

Record the go/no-go per the design §6.5. **If no-go, stop: do not do Tasks 1–9.** If go, keep the
result with the task report, then remove the worktree:

```bash
git worktree remove --force /home/local/weigl/oc-trees/quickheap-spike
git branch -D spike/static-core
```

- [ ] **Step 6: No merge**

Do not merge the spike and do not commit its files. Copy the go/no-go result into the task report;
the worktree and branch are removed in Step 5. No production files change in this task.

---

### Task 1: Core skeleton + static `classify`

**Files:**
- Create: `src/main/java/edu/kit/quickheap/QuickHeapCore.java`
- Create: `src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java`
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Modify: `verify/contracts.list`

**Interfaces:**
- Consumes: the spike’s go result; the design §6.2/§6.3.
- Produces: `static int classify(int[] pivots, int np, int x)` with the binary-search contract; `QuickHeap.push` calls it; the old private `classify` row is replaced by the core row.

- [ ] **Step 1: Write the failing core test**

```java
@Test void classifyFindsFirstPivotAtMostX() {
    int[] p = {5, 3, 1};
    assertEquals(0, QuickHeapCore.classify(p, 3, 5));
    assertEquals(1, QuickHeapCore.classify(p, 3, 4));
    assertEquals(2, QuickHeapCore.classify(p, 3, 1));
    assertEquals(3, QuickHeapCore.classify(p, 3, 0));
}
```

- [ ] **Step 2: Run it and verify it fails**

Run: `./gradlew test --tests '*QuickHeapCoreTest*'`
Expected: compile failure — `QuickHeapCore` does not exist.

- [ ] **Step 3: Create `QuickHeapCore` with `classify` and its JML**

Use the existing binary-search body and the exact contract from design §6.3. Then change
`QuickHeap.push` to call `QuickHeapCore.classify(pivots, np, x)` and delete the private `classify`.

- [ ] **Step 4: Add the core row to `contracts.list`**

Run `java -Xmx3g -jar verify/tools/key-cli/key-cli.jar list verify/project.key`, copy the exact
`QuickHeapCore::classify` contract name into `contracts.list` (theorem id `core-classify`), and
remove the old `QuickHeap::classify` row.

- [ ] **Step 5: Run tests and the row**

Run: `./gradlew test`
Expected: 22 existing + the new core test pass.

Run a one-row gate:
```bash
printf '%s\t%s\n' '<core classify contract name>' core-classify > /tmp/core-classify.list
KEY_LIST=/tmp/core-classify.list KEY_MAX_STEPS=150000 KEY_GUARD_S=120 bash verify/verify.sh
```
Expected: `KEY_RESULT` closed. If open, inspect the literal goals before changing anything; the
spike predicted which family remains.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeapCore.java \
        src/main/java/edu/kit/quickheap/QuickHeap.java \
        src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java \
        verify/contracts.list
git commit -m "refactor: extract static QuickHeapCore.classify with a closed contract"
```

---

### Task 2: `bucketFull` + static `append`

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeapCore.java`
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Modify: `src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java`
- Modify: `verify/contracts.list`

**Interfaces:**
- Produces: `static boolean bucketFull(int[] lens, int[] cap, int b)`; `static int append(int[] data, int[] start, int[] lens, int b, int x, int size)` returning the new size. `QuickHeap.push` uses them; the old `appendToBucket` row is replaced.

- [ ] **Step 1: Write the failing tests**

```java
@Test void appendWritesAtBucketStartPlusLen() {
    int[] data = {0, 0, 0, 0}; int[] start = {2}; int[] lens = {0};
    assertEquals(1, QuickHeapCore.append(data, start, lens, 0, 7, 0));
    assertEquals(7, data[2]);
    assertEquals(1, lens[0]);
}

@Test void bucketFullComparesLenAndCap() {
    int[] lens = {2}; int[] cap = {2};
    assertTrue(QuickHeapCore.bucketFull(lens, cap, 0));
    cap[0] = 3; assertFalse(QuickHeapCore.bucketFull(lens, cap, 0));
}
```

- [ ] **Step 2: Run and verify failure**

Run: `./gradlew test --tests '*QuickHeapCoreTest*'`
Expected: compile failure (methods missing).

- [ ] **Step 3: Implement and add the contract**

Move the append logic from `appendToBucket` into `append`; add the full rep-invariant pre/post and
the append-content/multiset clauses from design §6.3. Modify `QuickHeap.push`:

```java
public void push(int x) {
    int b = QuickHeapCore.classify(pivots, np, x);
    if (QuickHeapCore.bucketFull(lens, bucketCap, b)) growBucketArray(b);
    size_ = QuickHeapCore.append(bucketData, bucketStart, lens, b, x, size_);
}
```

Delete the private `appendToBucket` and remove its row; add `core-append` and `core-bucketFull` rows
(exact names from `key-cli list`).

- [ ] **Step 4: Run tests and the rows**

Run: `./gradlew test` (expected: green).
Run the two rows with `KEY_LIST` (expected: `KEY_RESULT` closed for each).

- [ ] **Step 5: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeapCore.java \
        src/main/java/edu/kit/quickheap/QuickHeap.java \
        src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java \
        verify/contracts.list
git commit -m "refactor: static append and bucketFull with closed contracts"
```

---

### Task 3: Static growth helpers + facade growth

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeapCore.java`
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Modify: `src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java`
- Modify: `verify/contracts.list`

**Interfaces:**
- Produces: `grownCaps`, `prefixStarts`, `copiedArena`, `doubled`, `doubledPivots` (design §6.2); the facade’s `growBucketArray`, `growBucketCapacity`, `growPivotCapacity` delegate and assign. The old `grow*Capacity` rows are replaced by the core `doubled` row(s).

- [ ] **Step 1: Write the failing tests**

```java
@Test void grownCapsDoublesOnlyBucket() {
    assertArrayEquals(new int[]{32, 4}, QuickHeapCore.grownCaps(new int[]{16, 4}, 2, 0));
    assertArrayEquals(new int[]{16, 8}, QuickHeapCore.grownCaps(new int[]{16, 4}, 2, 1));
}

@Test void prefixStartsUsesCapacities() {
    assertArrayEquals(new int[]{0, 32}, QuickHeapCore.prefixStarts(new int[]{32, 4}, 2));
}

@Test void copiedArenaPreservesLiveElements() {
    int[] data = {10, 11, 20};
    int[] start = {0, 2}; int[] lens = {2, 1};
    int[] newCap = {4, 2}; int[] newStart = {0, 4};
    int[] out = QuickHeapCore.copiedArena(data, start, lens, newStart, newCap, 2);
    assertArrayEquals(new int[]{10, 11, 0, 0, 20, 0}, out);
}

@Test void doubledCopiesLivePrefix() {
    assertArrayEquals(new int[]{1, 2, 0, 0, 0, 0}, QuickHeapCore.doubled(new int[]{1, 2, 3}, 2));
}
```

- [ ] **Step 2: Run and verify failure**

Run: `./gradlew test --tests '*QuickHeapCoreTest*'`
Expected: compile failure.

- [ ] **Step 3: Implement the pure helpers and contracts**

Move the loops from `growBucketArray`, `growBucketCapacity`, and `growPivotCapacity` into the core
functions; each returns a fresh array (no reference stores into array slots). Replace the facade
bodies with assignments:

```java
private void growBucketArray(int b) {
    int[] newCap = QuickHeapCore.grownCaps(bucketCap, nb, b);
    int[] newStart = QuickHeapCore.prefixStarts(newCap, nb);
    int[] newData = QuickHeapCore.copiedArena(bucketData, bucketStart, lens, newStart, newCap, nb);
    bucketData = newData; bucketStart = newStart; bucketCap = newCap;
}
```

`growBucketCapacity`/`growPivotCapacity` assign `doubled`/`doubledPivots` results; if you remove
those private methods, update their call sites in `drainBottom`/`ensureDrainCapacity` to the same
assignments. Add the design §6.3 contracts (capacity doubling, live-entry preservation, content
preservation, bounds/separation) and replace the old rows with the core rows.

- [ ] **Step 4: Run tests and rows**

Run: `./gradlew test` (expected: green).
Run the core growth rows (expected: closed). If `copiedArena` leaves `\sum` content goals, use the
design’s per-bucket split helper/terminating lemma plan; do not weaken the content clause.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeapCore.java \
        src/main/java/edu/kit/quickheap/QuickHeap.java \
        src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java \
        verify/contracts.list
git commit -m "refactor: pure static growth helpers with closed content contracts"
```

---

### Task 4: Static `partition`

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeapCore.java`
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Modify: `src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java`
- Modify: `verify/contracts.list`

**Interfaces:**
- Produces: `static int partition(int[] b, int len, int pidx, int[] moved)`; `drainBottom`/`pop` call it. The old `partition` row is replaced.

- [ ] **Step 1: Write the failing tests (including the tie rule)**

```java
@Test void partitionKeepsAtOrAbovePivotAndMovesSmaller() {
    int[] b = {3, 1, 4, 1, 5}; int[] moved = new int[5];
    int kept = QuickHeapCore.partition(b, 5, 0, moved);
    assertEquals(3, kept);
    assertEquals(3, b[0]); assertEquals(4, b[1]); assertEquals(5, b[2]);
    assertEquals(1, moved[0]); assertEquals(1, moved[1]);
    // the tail of b is stale and deliberately not asserted
}

@Test void partitionTieRuleMovesEqualsAfterPivot() {
    int[] b = {2, 2, 2}; int[] moved = new int[3];
    int kept = QuickHeapCore.partition(b, 3, 1, moved);
    assertEquals(2, kept);
    assertEquals(2, b[0]); assertEquals(2, b[1]);
    assertEquals(2, moved[0]);
}
```

- [ ] **Step 2: Run and verify failure**

Run: `./gradlew test --tests '*QuickHeapCoreTest*'`
Expected: compile failure.

- [ ] **Step 3: Move the implementation and contract**

Move `partition` (including the `orig` snapshot) into the core; keep `@helper` and the exact
kept/moved/multiset/progress contract from the current Java file/design §6.3. Change `drainBottom`
to call `QuickHeapCore.partition`. Replace the gate row.

- [ ] **Step 4: Run tests and the row**

Run: `./gradlew test` (expected: green).
Run the `partition` row (expected: closed). If the multiset clause is open, use the design’s
terminating `bsum` helper plan; do not delete the clause.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeapCore.java \
        src/main/java/edu/kit/quickheap/QuickHeap.java \
        src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java \
        verify/contracts.list
git commit -m "refactor: static partition with closed split/multiset contract"
```

---

### Task 5: Eliminate the custom arithmetic layer + static `randomIndex`

**Files:**
- Modify: `verify/project.key`
- Create (only if the spike chose helper contracts): `src/main/java/edu/kit/quickheap/ArithmeticFacts.java`
- Modify: `src/main/java/edu/kit/quickheap/QuickHeapCore.java`
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Modify: `src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java`
- Modify: `verify/contracts.list`
- Modify: `verify/README.md`

**Interfaces:**
- Produces: `static int randomIndex(long state, int len, long[] stateOut)` with the range/update contract; the final `project.key` contains no custom `userTaclets1` rules; the arithmetic facts are built-in lemmas or proved helper rows.

- [ ] **Step 1: Apply the spike’s arithmetic method**

Use exactly the method that closed in Task 0. If it used built-in KeY lemmas, remove the `\rules`
block and set the required rule-set options in `\settings`. If it used helper contracts, add
`ArithmeticFacts.java` with the exact static methods/contracts from the spike and add their rows to
`contracts.list`.

- [ ] **Step 2: Write the failing `randomIndex` test**

```java
@Test void randomIndexIsInRangeAndAdvancesState() {
    long[] out = new long[1];
    long s0 = 123456789L;
    int idx = QuickHeapCore.randomIndex(s0, 10, out);
    assertEquals((int) ((s0 * QuickHeapCore.RNG_MULT + QuickHeapCore.RNG_ADD) >>> 33) % 10, idx);
    assertEquals(s0 * QuickHeapCore.RNG_MULT + QuickHeapCore.RNG_ADD, out[0]);
    assertTrue(idx >= 0 && idx < 10);
}
```

Make `RNG_MULT`/`RNG_ADD` package-private constants in the core.

- [ ] **Step 3: Run and verify failure**

Run: `./gradlew test --tests '*QuickHeapCoreTest*'`
Expected: compile failure (method/constants missing).

- [ ] **Step 4: Implement and move the row**

Move the LCG step and index computation into `QuickHeapCore.randomIndex`; add the design §6.3
contract (range, state update, cast safety). `drainBottom` calls it. Remove the old
`QuickHeap::randomIndex` row and add the core row. Delete the custom `\rules` from `project.key`
and set `USER_TACLETS_OPTIONS_KEY1` to `USER_TACLETS_OFF` (or remove the key) now; the final gate
must not use them.

- [ ] **Step 5: Re-run every row that used the old layer**

Run the full gate. Expected: every previously closed row stays closed; `randomIndex` closes without
the custom rules. If a row regresses, prove the needed arithmetic fact as a helper row; do not
restore the custom rules.

- [ ] **Step 6: Commit**

```bash
git add verify/project.key src/main/java/edu/kit/quickheap/ArithmeticFacts.java \
        src/main/java/edu/kit/quickheap/QuickHeapCore.java \
        src/main/java/edu/kit/quickheap/QuickHeap.java \
        src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java \
        verify/contracts.list verify/README.md
git commit -m "verify: replace custom arithmetic taclets with proved facts; static randomIndex"
```

---

### Task 6: Full `push` contract (chain + multiset)

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeapCore.java`
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Modify: `verify/contracts.list`

**Interfaces:**
- Produces: `push` requires/ensures the full bookkeeping + element/pivot chain; `ensures size_ == old + 1` and the multiset gains exactly one `x`. Core `append` carries the same chain clauses. No new public API.

- [ ] **Step 1: Write the contract before the proof**

Add the chain pre/post to the core `append` and public `push` contracts per design §6.3, plus the
existing multiset shift. Do not change the bodies yet.

- [ ] **Step 2: Run the gate row and record the open goals**

Expected: open; capture the literal goal shapes. The spike predicts the null family is gone for
static methods; the remaining goals should be the chain/multiset obligations.

- [ ] **Step 3: Close the goals**

Use the design’s chain-split helper methods and the existing `classify`/`append` contracts. If the
multiset obligation needs a `bsum` split/induction fact, add it as a terminating built-in/proved
helper, not a divergent rule. Iterate until the row is closed.

- [ ] **Step 4: Run tests and the row**

Run: `./gradlew test` (expected: green).
Run the `push` row (expected: closed).

- [ ] **Step 5: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeapCore.java \
        src/main/java/edu/kit/quickheap/QuickHeap.java \
        verify/contracts.list
git commit -m "verify: close push with chain and multiset preservation"
```

---

### Task 7: `drainBottom` + full `pop` (minimum/present/multiset)

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeapCore.java`
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Modify: `src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java`
- Modify: `verify/contracts.list`

**Interfaces:**
- Produces: `static int drainBottom(...)` with the full rep invariant, chain, `size_ == old - 1`, result-is-minimum, result-was-present, multiset-minus-one; `pop` delegates and returns the value; the facade counters (`nb`, `np`, `size_`, `state`) are updated from `out`/`stateOut`.

- [ ] **Step 1: Write the failing core test**

```java
@Test void drainBottomReturnsMinimumAndRemovesExactlyOne() {
    // small heap: one bucket of three elements, with worst-case bookkeeping capacity
    int[] data = {5, 2, 7, 0, 0, 0};
    int[] start = new int[4]; int[] cap = new int[4]; int[] lens = new int[4];
    start[0] = 0; cap[0] = 3; lens[0] = 3;
    int[] pivots = new int[4]; int[] out = new int[3]; long[] stateOut = new long[1];
    int v = QuickHeapCore.drainBottom(data, start, cap, lens, 1, 0, pivots, 3, 1L, stateOut, out);
    assertEquals(2, v);                 // minimum
    assertEquals(2, out[0]);            // new size
    java.util.Set<Integer> live = new java.util.HashSet<>();
    for (int b = 0; b < out[1]; b++) {
        for (int i = 0; i < lens[b]; i++) live.add(data[start[b] + i]);
    }
    assertEquals(java.util.Set.of(5, 7), live);
}
```

The loop reads the live region through the updated `start`/`lens`; the exact bucket layout is not
part of the test, only the multiset after removing the minimum.

- [ ] **Step 2: Run and verify failure**

Run: `./gradlew test --tests '*QuickHeapCoreTest*'`
Expected: compile failure.

- [ ] **Step 3: Move `drainBottom` and add the snapshot**

Move the drain loop into the core. Add the local `int[] orig` snapshot of all live elements at
entry and the loop invariant that the current heap multiset equals the `orig` multiset. The core
draws from `randomIndex(state, len, stateOut)` and updates `state` locally. Set
`out[0] = new size`, `out[1] = new nb`, `out[2] = new np`, `stateOut[0]` at every exit.

- [ ] **Step 4: Add the full `pop` contract and facade delegation**

Add the design §6.3 `pop` clauses (minimum, present, multiset minus one, chain, size). Make the
facade `pop` ensure drain capacity (`ensureDrainCapacity(len)`), call the core, assign the counters,
and return the value. Add the core/facade rows; remove the old `pop`/`drainBottom` rows.

- [ ] **Step 5: Prove and run**

Run the core `drainBottom` and facade `pop` rows. Expected: open first (snapshot/multiset goals);
then close using the snapshot invariant and chain-split helpers. Run `./gradlew test` (green).
If a row cannot fit the canonical budget, record a per-row release budget; do not weaken the
clauses.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeapCore.java \
        src/main/java/edu/kit/quickheap/QuickHeap.java \
        src/test/java/edu/kit/quickheap/QuickHeapCoreTest.java \
        verify/contracts.list
git commit -m "verify: close drainBottom/pop with minimum, presence, and multiset clauses"
```

---

### Task 8: Public chain proofs and the strict/fallback decision

**Files:**
- Modify: `src/main/java/edu/kit/quickheap/QuickHeap.java`
- Modify: `verify/contracts.list` (only if a public model predicate is added)
- Modify: `README.md`, `verify/README.md` (status wording)

**Interfaces:**
- Consumes: the proved core rows and the public `push`/`pop` contracts.
- Produces: public `push`/`pop` rows closed with the literal chain, or a documented core-only fallback.

- [ ] **Step 1: Run the public rows with the literal chain**

Run `QuickHeap::push` and `QuickHeap::pop` at the canonical budget. Record the literal open goals.

- [ ] **Step 2: If null-family goals remain, try the public model predicate**

Add a JML model/ghost predicate or small summary for the chain (exact form chosen from the remaining
goals; keep it equivalent to the chain, not a weakening). Re-run the public rows. If they close,
keep it and add its row.

- [ ] **Step 3: If they still do not close, record the fallback**

Do **not** call the result full verification. Update the status table: core rows closed; public
`push`/`pop` rows open with the null family; the facade is a thin, reviewed delegation. Leave the
strict status visible. (This is the approved fallback; it is a documented outcome, not a failure
hidden in prose.)

- [ ] **Step 4: Run tests and the full gate; record the status**

Run: `./gradlew test` (green) and `bash verify/verify.sh` (record every row and budget). Update the
single-source status table.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/edu/kit/quickheap/QuickHeap.java README.md verify/README.md verify/contracts.list
git commit -m "verify: public chain rows (or documented core-only fallback)"
```

---

### Task 9: CI, final gate, and status of record

**Files:**
- Create: `.gitlab-ci.yml`
- Modify: `README.md`, `verify/README.md`, `verify/contracts.list` (if any row names changed)
- Modify: `verify/Makefile` only if the command changes

**Interfaces:**
- Produces: CI that runs tests and the gate non-blocking while red; the final status table; the gate flips to blocking only when every row is closed.

- [ ] **Step 1: Add `.gitlab-ci.yml`**

```yaml
stages: [test, verify]

test:
  stage: test
  image: eclipse-temurin:21-jdk
  script:
    - chmod +x gradlew
    - ./gradlew test

verify:
  stage: verify
  image: eclipse-temurin:21-jdk
  timeout: 30m
  allow_failure: true
  script:
    - bash verify/verify.sh
```

- [ ] **Step 2: Run the final local gate**

Run: `KEY_MAX_STEPS=150000 KEY_GUARD_S=120 bash verify/verify.sh`
Expected: every row closed (or the approved documented fallback rows clearly marked). If a row
needs a release budget, record it in the status table.

- [ ] **Step 3: Update the status of record**

Update the single authoritative table (README) with: contract, status, budget; list any fallback
row explicitly; update `verify/README.md` supporting evidence and the plan status. Remove the
“14/14” framing; use “all rows in `contracts.list`” or the explicit fallback.

- [ ] **Step 4: Flip CI blocking only if the gate is fully green**

If every row is closed, remove `allow_failure: true` and commit; otherwise leave it non-blocking
and state why.

- [ ] **Step 5: Commit**

```bash
git add .gitlab-ci.yml README.md verify/README.md verify/contracts.list verify/Makefile
git commit -m "ci: run tests and the KeY gate; record the final verification status"
```

---

## Self-Review

**Spec coverage:** The design’s architecture (§6.1) → Tasks 1–4; state/output encoding (§6.2) → Tasks 1–3, 5, 7; contracts/chain/pop (§6.3) → Tasks 1–7; proof strategy/lemmas (§6.4) → Tasks 3–7; spike (§6.5) → Task 0; milestones (§6.6) → Tasks 0–9; risks (§6.7) → the constraints and each task’s stop conditions; decisions (§6.8) → Global Constraints and Tasks 5, 8, 9. The human’s choices (strict public rows with fallback, canonical-first budget, non-blocking CI, no custom taclets) are in the Global Constraints and Tasks 5/8/9.

**Step scan:** Every task has a failing test or a failing proof before the implementation, a run/verify step, and a commit. Proof tasks name the row and the command; they do not prescribe a proof transcript. Growth/output encodings are pinned by tests.

**Type consistency:** `QuickHeapCore` signatures in Tasks 1–7 match design §6.2 (`classify`, `bucketFull`, `append`, `grownCaps`, `prefixStarts`, `copiedArena`, `doubled`, `doubledPivots`, `randomIndex`, `partition`, `drainBottom`). `out[0..2]` and `stateOut[0]` are consistent between Task 7’s core and facade. `RNG_MULT`/`RNG_ADD` are introduced in Task 5.

**Review Focus:** Duplicate keys → Task 4 tie test and Task 7 multiset test; empty/last pop → Task 7 counter test + existing empty test; growth/relocation → Task 3 content test; extremes/LCG → Task 5 range test + existing extreme tests; facade/snapshot → Task 7 snapshot test + existing differential suite.

**Proportion:** The plan names signatures, tests, and commands; it does not paste the full JML or implementation bodies. The design carries the contract shapes.

**Known dependency:** Task 0 is a hard gate. If it returns no-go, Tasks 1–9 do not start; that is the approved stopping point.
