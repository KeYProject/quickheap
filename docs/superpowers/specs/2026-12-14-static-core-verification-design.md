# Static-Core KeY Verification — Design

**Date:** 2026-12-14
**Status:** **Stopped at Task 0 (2026-12-14): the static-core spike was a NO-GO.** Tasks 1–9 were not
started. See [`2026-12-14-static-core-spike-result.md`](2026-12-14-static-core-spike-result.md).
**Supersedes:** the verification-architecture portions of `2026-11-11-quickheap-design.md`
**Owner:** agent, with human approval at this document

---

## 1. Intent and why

The original project goal was **full functional correctness of the QuickHeap proved by KeY**
(`2026-11-11-quickheap-design.md` §1). Today the honest gate reports **7 of 14 contracts closed**:
both constructors, `size`, `isEmpty`, `growPivotCapacity`, `growBucketCapacity`, and `randomIndex`.
Every contract that touches element ordering or content is open:

`classify`, `push`, `appendToBucket`, `partition`, `growBucketArray`, `drainBottom`, `pop`.

That is not enough for a priority queue. In particular, `pop`'s current contract only says
`size_ == \old(size_) - 1`; it does not state that the returned value is a minimum, that it was
present, or that exactly one occurrence was removed. The class invariant deliberately excludes the
element/pivot chain, and `push`/`appendToBucket` do not promise it either, so the contracts do not
compose at the API boundary even if the open proofs were closed.

This design changes the *shape of the verified code*, not the algorithm or the public API, so the
proof obligations become tractable to KeY:

* all algorithm code moves into **static methods** whose state is passed as parameters;
* `QuickHeap` remains the public facade holding the fields, delegating to the static core;
* the full element/pivot chain and the functional `pop` clauses become explicit contracts;
* the spike below decides whether this is feasible before the full refactor.

---

## 2. Current evidence (2026-12-14)

* `./gradlew test --rerun-tasks`: **22/22 tests pass** (differential vs `PriorityQueue`,
  determinism, structure, stress).
* `bash verify/verify.sh` (key-cli, KeY 3.1.0-dev, `KEY_MAX_STEPS=150000`,
  `KEY_GUARD_S=120`): documented **7/14 closed**; `KEY_RESULT` is the only authority.
* `classify`/`pop` leave null-disjunction-shaped goals; the other mutators additionally leave
  `\sum`/array-content goals. The project’s own deep dive
  (`verify/README.md` §"Deep dive 2026-11-21") records that **static methods with exact contracts
  close**, while instance methods with bounded contracts leave the null family. That is the
  empirical basis for this design.
* Current proof status and per-contract evidence: `README.md` status table and
  `verify/README.md`.

---

## 3. Goals, non-goals, anti-goals

### Goals

1. **Every contract in `verify/contracts.list` closed** under the existing honest gate
   (`Proof.closed()` / `KEY_RESULT`). This includes the historical 14 `QuickHeap` rows **and the
   new `QuickHeapCore` rows**. The “14/14” denominator is retired as a success metric: under
   `methodExpansion:modularOnly`, a closed facade row that calls a core method only proves the
   delegation, because the called contract is assumed. The core contracts must be gate rows
   themselves.
2. **`pop` fully specified and proved**: size decreases by one; the result is a minimum of the
   pre-state; the result occurred in the pre-state; the multiset loses exactly one occurrence of
   the result.
3. **`push` fully specified and proved**: size increases by one; the multiset gains exactly one
   `x`; the chain is preserved.
4. **Chain composition at the API boundary**: every public mutator has the chain in its contract
   (pre and post) or the chain is otherwise available to clients; constructors establish it for
   the empty heap.
5. **Behaviour unchanged**: public API and all 22 tests stay green; no test weakening.
6. **Exact frames** for every method; no `assignable \everything`.
7. **No custom trusted taclets in the final gate**: the arithmetic facts currently supplied by the
   `userTaclets1` layer are either replaced by KeY’s own proved lemmas or proved as explicit
   helper contracts. The final `verify/project.key` does not depend on unproved problem taclets.
   Any remaining non-gate assumption is named in `verify/README.md`.

### Non-goals

* Performance tuning or benchmarks (Task 10 remains out of scope).
* Changing the public API, the algorithm’s semantics, or the deterministic LCG.
* Proving the KeY engine itself or the `key-cli` binary.
* Replacing the flat-arena layout unless the spike shows it is the blocker.
* Proving the KeY engine’s built-in lemmas from first principles; using a built-in lemma that the
  engine ships and can justify is acceptable, a custom unproved taclet is not.

### Anti-goals

* Closing rows by weakening contracts, deleting clauses, or accepting `\everything` frames.
* Adding unsound or unguarded taclets to make a proof close.
* Leaving the custom `userTaclets1` arithmetic rules in the final gate and calling the result
  verified.
* Calling an open null-disjunction goal a “side condition” and treating the row as verified.
* Changing tests to hide a behavioural regression.

---

## 4. Constraints

* Verified code: Java 11 language level; no generics, lambdas, enums, library collections,
  `System.arraycopy`, or `java.util.Random`.
* KeY 3.1.0-dev via the committed `key-cli`; canonical `verify/project.key` settings; gate
  `verify/verify.sh` unchanged in semantics.
* No array slot may store a freshly allocated array reference (`arrayStoreValid` WD was the
  reason for the flat arena). The core therefore stores only `int` values in arrays and passes
  array references as parameters; growth helpers return fresh arrays.
* `\old` is not available inside loop invariants; loops use local snapshots.
* Exact frames and the honest gate stay in place.
* **Budget:** canonical `KEY_MAX_STEPS=150000` / `KEY_GUARD_S=120` is tried first. A row that cannot
  fit may use a documented per-row budget; both the canonical and release numbers are recorded.
  The status table names which budget closed each row.
* **CI:** tests plus the KeY gate are run in CI while the gate is red, with the gate **non-blocking**
  (`allow_failure`); it becomes blocking once every row is closed. A red gate must not be presented
  as green.
* **Trust:** the final gate does not enable the custom `userTaclets1` rules. The arithmetic facts
  must be built-in KeY lemmas that the engine ships and can justify, or explicit helper contracts
  that are themselves gate rows.
* **Public rows:** the public `push`/`pop` rows are the primary target. If they retain the null
  family after the static core is proved, “core rows verified + thin documented facade” is an
  explicit fallback recorded in the status, not silently called full verification.
* Public class `edu.kit.quickheap.QuickHeap` keeps its API (`push`, `pop`, `size`, `isEmpty`,
  constructors) and package-private `isHealthy` for tests.

---

## 5. Approaches considered

### A. Static core + thin instance facade (chosen)

Move the algorithm into `QuickHeapCore` static methods taking arrays/counters as parameters. The
instance class becomes a facade. The engine’s null-disjunction family comes from `self.field`
dereferences after the class-invariant axiom; a static method has neither `self` nor a class
invariant, and its array parameters have explicit non-null preconditions. This is also the pattern
that has already closed in this project (static, exact contracts). The full chain and functional
clauses move into explicit core contracts.

Trade-off: a real refactor (new class, delegation, growth plumbing, output parameters), but it
targets the measured root cause and preserves behaviour.

### B. Auxiliary summary state in the current class

Add ghost `bucketMin[]`/`bucketMax[]` (and a content summary) maintained by every mutator; the
invariant reads summaries instead of `bucketData[bucketStart[b]+j]`. This removes the nested-read
WD, but keeps instance-method null splits, which the deep dive identifies as the harder wall. It
likely becomes A plus extra state.

### C. Proof scripts and lemma engineering on the current code

Keep the architecture; write per-theorem scripts, a `bsum` split lemma layer, and non-null/chain
lemmas, seeding from the saved partial proofs. Least code churn, but the repository’s probes
concluded the null wall needs an engine fix and `bsum` lemmas diverge. Highest risk of never
converging.

**Decision:** A, with a go/no-go spike first. If the spike shows the null family persists for
parameter arrays, stop and reassess B/C before refactoring in earnest.

---

## 6. Design

### 6.1 Architecture

```
edu.kit.quickheap.QuickHeap        public facade; owns fields and the LCG state;
                                   public API, class invariant (bookkeeping only),
                                   delegation to Core, package-private isHealthy
edu.kit.quickheap.QuickHeapCore    package-private final class; static methods;
                                   all algorithms and the full rep contracts
```

* **Facade responsibilities:** read fields, pass references/scalars to `Core`, assign returned
  arrays/counters, keep the class invariant. The facade must not dereference an array field
  (`bucketData[i]`, `lens[b]`, …) in verified methods; such reads move to `Core` helpers. Scalar
  field reads (`size_`, `nb`, `np`) and array-length reads are allowed if the proof accepts them
  (the existing closed `grow*Capacity` proofs already read field-array lengths).
* **Core responsibilities:** all loops, array content access, growth, partition, drain. No instance
  state, no `self`, no class invariant. Every method states the full rep invariant it needs and
  preserves in its contract.

### 6.2 State representation and core API shape

All state is passed by value or by array reference; no object holding the heap is passed (that
would reintroduce instance-field dereferences). Multi-valued results use a caller-supplied
`int[] out` (allocated fresh by the facade), whose contents are fixed by the core postcondition.

Sketch (exact signatures are the builder’s call; the constraints are):

```java
final class QuickHeapCore {
    static int classify(int[] pivots, int np, int x);

    static int append(int[] data, int[] start, int[] lens, int b, int x, int size);
    // requires lens[b] < cap[b]; returns size + 1

    static boolean bucketFull(int[] lens, int[] cap, int b);

    static int[] grownCaps(int[] cap, int nb, int b);          // pure, returns fresh array
    static int[] prefixStarts(int[] caps, int nb);              // pure
    static int[] copiedArena(int[] data, int[] start, int[] lens,
                             int[] newStart, int[] newCaps, int nb); // pure

    static int[] doubled(int[] a, int live);                    // pure: length 2*a.length,
                                                                // copies the first `live` entries
    static int[] doubledPivots(int[] pivots, int np);           // pure

    static int randomIndex(long state, int len, long[] stateOut);
    // returns an index in [0, len); stateOut[0] = next LCG state

    static int partition(int[] b, int len, int pidx, int[] moved);

    static int drainBottom(int[] data, int[] start, int[] cap, int[] lens,
                           int nb, int np, int[] pivots, int size,
                           long state, long[] stateOut, int[] out);
    // returns the popped value; out[0] = new size, out[1] = new nb, out[2] = new np
    // stateOut[0] = updated LCG state
}
```

The currently closed `QuickHeap.randomIndex`, `growBucketCapacity`, and `growPivotCapacity` rows
move to core contracts; they are not kept as dead code. The historical seven-row list is therefore
replaced by a larger list in which the relocated contracts appear under their core names. The
static `randomIndex`/`long[]` state encoding is a spike item.

Growth plumbing: the facade ensures capacities before calling a content-mutating core method, or
assigns the fresh arrays returned by a pure core function. The core never assigns a new array to a
parameter. For `pop`/`drainBottom`, the facade may pre-grow the bookkeeping arrays to
`nb + bottomLen` / `np + bottomLen` (the worst case of one new bucket per iteration), so the core
loop never needs to reassign references. Pre-growing can allocate O(n) extra; that is accepted
under the performance non-goal and revisited only if it breaks tests or the spike.

The LCG state may stay a facade `long` field; the core receives the current state and returns the
next one through `long[] stateOut` (or the facade may precompute the pivot choices only if that
does not change the algorithm’s distribution — it must not). Correctness of `drainBottom` remains
pivot-agnostic: its contract accepts any in-range pivot the loop draws.

### 6.3 Contracts

**Core rep invariant** (stated explicitly in pre/post; not a class invariant):

* non-null arrays; `np >= 0`; `nb == np + 1`;
* `bucketStart.length == bucketCap.length == lens.length >= nb`; `pivots.length >= np`;
* per-bucket bounds, `lens[b] <= bucketCap[b]`, regions inside `bucketData`, regions separated;
* pivots non-increasing;
* `size_ == Σ lens[b]`;
* liveness: non-bottom buckets non-empty; bottom non-empty when `size_ > 0`; empty characterisation;
* **element/pivot chain**: every element of bucket `b` is `>= pivots[b]` (if `b < np`) and
  `<= pivots[b-1]` (if `b > 0`).

**Public facade contracts:**

* constructors: establish the bookkeeping invariant and the (vacuous) chain for the empty heap;
* `push`: `requires` bookkeeping + chain; `ensures` chain, `size_ == old + 1`, and the multiset
  gains exactly one `x`;
* `pop`: `requires 0 < size_` + chain; `ensures` chain, `size_ == old - 1`, the result is a
  minimum of the pre-state, the result occurred in the pre-state, and the multiset loses exactly
  one occurrence of the result;
* `size`/`isEmpty`: unchanged, exact;
* private facade helpers mirror the core contracts; facade proofs are delegation proofs.

The class invariant stays the current bookkeeping subset. The chain is a **method-level rep
invariant**: public `push`/`pop` require and ensure it; constructors establish it. This avoids
re-introducing the class-invariant WD failure while still letting clients reason about results.

**Frames:** exact as today; no `\everything`. The core methods’ `assignable` lists the parameter
arrays/regions they write; the facade’s lists its fields.

### 6.4 Proof strategy

Prove in dependency order, measuring the gate after each milestone:

1. `classify`, `bucketFull`, `append`.
2. Growth pure functions (`grownCaps`, `prefixStarts`, `copiedArena`, `doubled`, `doubledPivots`)
   and the facade growth helpers.
3. `partition`.
4. `push` (facade + core).
5. `drainBottom` and `pop` (facade + core), including the functional clauses.
6. Re-check the seven already-closed rows and the new facade proofs.

Lemmas:

* **Replace the custom `userTaclets1` layer.** For each arithmetic fact, either use a built-in KeY
  lemma that the engine ships and can justify, or prove an explicit helper contract as a gate row.
  The static `randomIndex` must close without the custom taclets. The unsigned-shift fact needs a
  guard (`1 <= n && n <= 63`) or a use-specific `n = 33` proof; the unguarded statement is not a
  general truth. Add and prove a cast-range fact for `(int)(state >>> 33)`.
* If neither route closes a required arithmetic fact, the spike is a **no-go** and the trust
  decision is escalated; do not reintroduce a custom rule to make the gate green.
* Add `bsum` split/induction facts only as terminating, well-guarded built-in rules or proved
  helper contracts; do not enable the non-terminating `bsum_def` ad hoc. Any custom rule that
  remains must itself be justified and recorded.
* Add chain-split helper methods (e.g. bottom bucket versus the rest) with their own contracts.
* For `drainBottom`, snapshot the pre-state multiset into a local `int[] orig` (or an equivalent
  model) because loop invariants cannot use `\old`; the snapshot cost is accepted.

The gate is the same `verify/verify.sh`; each row must end in `KEY_RESULT status: "closed"`.
If a row needs a per-theorem script, add it under `verify/scripts/`; do not weaken the contract.

### 6.5 Spike (go/no-go, before the full refactor)

Build a throwaway branch/worktree (per the global worktree rule, under
`/home/local/weigl/oc-trees/`) containing only:

1. a static `classify(int[] pivots, int np, int x)` with the existing binary-search invariant and
   exact postcondition;
2. a static `append(int[] data, int[] start, int[] lens, int b, int x, int size)` with a
   single-bucket multiset postcondition;
3. a small static `partition(int[] b, int len, int pidx, int[] moved)` with the kept/moved/multiset
   contract on a tiny arena;
4. one method that writes an `int[] out` and returns, to validate the output encoding;
5. a static growth pure function returning a fresh array, to validate reference-return growth;
6. a **whole-heap multiset/snapshot obligation** on a tiny arena (two buckets, a few elements):
   flatten/copy the live elements, perform one split and one removal, and prove the multiset loses
   exactly one occurrence of the removed value. This exercises the `bsum`/snapshot family, not just
   a single-bucket count;
7. a static `randomIndex(long state, int len, long[] stateOut)` with the range contract and the
   updated-state postcondition, to validate the deterministic-draw encoding;
8. the arithmetic facts item 7 needs, **closed without the custom `userTaclets1` layer**: built-in
   KeY lemmas where available, explicit helper contracts where not, including the use-specific
   shift and cast-range facts.

Run `key-cli` on these contracts under the canonical settings and record:

* whether any `self.field = null` disjunction appears (acceptance: **none**);
* whether `classify` closes (or leaves only arithmetic goals the lemma layer handles);
* whether `append`/`partition` close their non-sum clauses and what sum residue remains;
* whether the tiny **whole-heap** multiset/snapshot obligation closes;
* whether the `int[] out`, `long[] stateOut`, and fresh-array-return encodings close;
* whether the static `randomIndex` and its arithmetic facts close **without** the custom
  `userTaclets1` rules.

**Go** only if the null family is gone, `classify` closes, the non-sum clauses of
`append`/`partition` close, **the tiny whole-heap multiset/snapshot obligation closes**, the
output/state/growth encodings close, and the `randomIndex` arithmetic closes without custom
taclets. **No-go** if static parameter methods still produce the null disjunctions, if the tiny
whole-heap sum cannot be closed, if the arithmetic facts cannot be closed without custom taclets,
or if the encodings add unclosable obligations; stop and reassess B/C. A go with the sum obligations untested is not acceptable: the
sum family is the historical blocker, so the spike must measure it before the refactor. The spike
is throwaway; nothing from it is merged.

### 6.6 Milestones

| # | Milestone | Exit criterion |
|---|---|---|
| 0 | Spike | go/no-go report; no merged code |
| 1 | Static core extraction | `QuickHeapCore` + facade delegation; 22/22 tests green; the historical seven rows still close; core contracts added to `contracts.list` (denominator grows); no new core row claimed closed yet |
| 2 | Easy helpers + relocated rows closed | `classify`, `append`, growth helpers, static `randomIndex`, and facade delegation closed; `randomIndex` and its arithmetic facts close **without** custom taclets; previously closed rows still closed; all core rows listed in the gate |
| 3 | `partition` + `push` closed | their functional contracts closed; facade `push` closed |
| 4 | `drainBottom` + `pop` closed | minimum/present/multiset clauses closed; facade `pop` closed |
| 5 | Trust + docs | custom `userTaclets1` rules removed or replaced by proved helper rows; residual claims honest; **every row in `contracts.list` closed**; status table no longer uses “14/14”; CI gate non-blocking is green and flips to blocking |

Each milestone records `./gradlew test --rerun` and `bash verify/verify.sh` in the commit/notes.
The canonical budget is tried first; if a row cannot fit `150000` steps / `120 s`, record the
per-row release budget and keep both numbers in the status table. Milestones 1–4 may be achieved at
the canonical budget while a later row needs a documented release budget.

### 6.7 Risks and mitigations

| Risk | Mitigation |
|---|---|
| Static parameter methods still leave null disjunctions | Spike acceptance; if no-go, stop and reassess B/C |
| `\sum` proofs diverge | Terminating lemmas, per-bucket split helpers, scripts; snapshot for `drainBottom` |
| Growth requires reassigning array references | Pure functions returning fresh arrays; facade assignment; pre-grow for drain |
| Pre-growing arrays costs O(n) memory per pop | Accepted non-goal; measure only if tests regress; alternative is a growth-aware core loop |
| Facade delegation proofs re-open the class-invariant null issue | Facade avoids array dereferences; keeps chain in method contracts, not the class invariant |
| The custom arithmetic layer cannot be eliminated | Use built-in KeY lemmas or proved helper contracts; if neither closes the facts, the spike is a no-go and the trust decision is escalated. Never reintroduce an unproved rule |
| CI gate is red during the refactor | Run it non-blocking (`allow_failure`); flip to blocking only when every row is closed; never report a red gate as green |
| Time/uncertainty | Spike gate and milestone exit criteria; stop after a no-go rather than forcing proofs |

### 6.8 Decisions settled from the builder check

1. **Core contracts are gate rows.** The success metric is “every row in `verify/contracts.list`
   closed,” not “14/14.” Under `methodExpansion:modularOnly`, facade rows assume called core
   contracts, so a facade-only closure would certify glue, not algorithms. `contracts.list`, the
   README status table, and the proof milestones must list the core rows; the denominator grows
   after extraction. (Builder question 1.)
2. **The spike must test the sum family.** It includes a tiny whole-heap multiset/snapshot
   obligation and the static `long[]` state encoding. A go with the `\sum` obligations untested is
   not acceptable; the sum family is the historical blocker. (Builder question 2.)
3. **The relocated closed rows stay verified.** `randomIndex`, `growBucketCapacity`, and
   `growPivotCapacity` move to core contracts rather than becoming dead code; the old rows are
   replaced in the gate list, and the static `long[]` state form is validated in the spike.
   (Builder question 4.)
4. **The internal shape and cost are accepted.** A package-private `QuickHeapCore` with the public
   API/tests unchanged is allowed; an O(n) snapshot in `drainBottom` and worst-case pre-growing for
   drain are accepted under the performance non-goal. If the spike is a no-go, B (auxiliary
   summaries) is the first fallback to evaluate before C (scripts/lemmas).
5. **Public facade criterion (human).** The public `push`/`pop` rows are tried strictly with the
   literal chain. If the null family persists there after the static core is proved, “core rows
   verified + thin documented facade” is an explicit fallback recorded in the status, not silently
   called full verification. A public model/ghost predicate is the next alternative if the fallback
   is not accepted.
6. **Budget (human).** Try canonical `150000` steps / `120 s` first. A row that cannot fit may use a
   documented per-row release budget (for example 600k / 240 s); both the canonical and release
   numbers stay in the status table.
7. **CI (human).** Tests plus the KeY gate run in CI now, with the gate non-blocking
   (`allow_failure`) while red; it becomes blocking once every row is closed.
8. **Trusted arithmetic layer (human).** It must be fully proved or replaced. The final gate does
   not rely on custom `userTaclets1` rules; use built-in KeY lemmas that the engine ships and can
   justify, or explicit helper contracts that are gate rows. If neither closes the facts, the spike
   is a no-go and the trust decision is escalated.
9. **Stopping point (human).** All rows closed, or a documented no-go after the spike. Do not force
   proofs by weakening contracts or reintroducing trusted rules.

### 6.9 Approval status

No open questions remain. The design is ready for human approval; after approval, the next step is
the written implementation plan (superpowers:writing-plans), starting with the throwaway spike.

### 6.10 What is left to the builder

Exact core API shape and growth plumbing, the snapshot representation for `drainBottom`, the
lemma/script set, per-contract proof order and measurements, and the spike’s concrete files. The
public API, the algorithm, the gate semantics, and the test suite are fixed by this design.
