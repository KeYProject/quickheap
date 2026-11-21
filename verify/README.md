# verify/ — KeY verification pipeline (key-cli, bundles KeY 3.1.0-dev)

## Pinned tool (2026-11-21)

| Role | Artifact |
|---|---|
| Prover driver | `verify/tools/key-cli/key-cli.jar` (committed; local build of `docs/keY-interface-requirements.md`) |
| Bundled KeY | 3.1.0-dev (`de/uka/ilkd/key/util/version` inside the jar) |
| Gate | `KEY_RESULT` `status: "closed"` ⇔ KeY `Proof.closed()`; exit 0 closed / 1 open / 2 timed_out / 3 error |
| Requires | JDK 17+ |

The previous driver (`verify/tools/key-citool-1.7.0/key-citool-1.7.0-all.jar`, KeY 3.0.0-rc,
github.com/wadoon/key-citool) is kept only as a cross-check artifact and is **not** used for the
gate. Proofs saved by key-cli (`verify/proofs/<theorem>.proof`, written for closed proofs only)
can be re-checked with `key-cli replay`.

## Why the gate must be `Proof.closed()` (soundness incident, 2026-11-12)

The raw KeY 3.0.0 `--auto` CLI **exits 0 and writes a `.proof` file even when a proof is not
closed** — e.g. `Number of goals remaining open: 1`/`Not proved` in the log with exit 0. The
project's first pipeline used `exit 0 && proof file exists` as its gate; every `.proof` committed
under it is a ~3.4 KB shell (settings + obligation header, **zero proof steps**). Consequently **all
theorems formerly marked "closed" (T1–T7 and the helper theorems) are actually unverified** and are
re-proven under the honest gate.

Both key-citool (until 2026-11-21) and key-cli (now) decide closure via KeY's `Proof.closed()` API.
key-cli reports it machine-readably in the last stdout line (`KEY_RESULT {"status": ...}`) and
exits non-zero for open proofs. It also selects contracts **by full canonical name**
(`--choose-contract '<NAME>'`), eliminating the hash-order listing instability of `\chooseContract`.

## CLI reference (as used here)

```bash
CLI=verify/tools/key-cli/key-cli.jar

# list contracts, stable order: '<IDX>\t<target>\t<NAME>'
java -Xmx3g -jar "$CLI" list verify/project.key

# prove one contract by full canonical name (150000 steps, 120 s search timeout)
java -Xmx3g -jar "$CLI" prove \
    --choose-contract 'edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::size()].JML normal_behavior operation contract.0' \
    --timeout 120000 \
    verify/project.key
# last stdout line: KEY_RESULT {"status": "closed|open|timed_out|error", "elapsedMs": ...}
# exit: 0 closed / 1 open / 2 timed_out / 3 error

# re-check a saved proof against its sources
java -Xmx2g -jar "$CLI" replay verify/proofs/size.proof   # REPLAY closed 0

# §5.2 settings file / selective strategy choices (no step-budget key exists)
java -Xmx3g -jar "$CLI" prove --settings-file verify/settings.json \
    --strategy-option intRules=intRules:unchecked verify/project.key
```

Verification is driven by `bash verify/verify.sh`, which reads `verify/contracts.list`
(tab-separated: contract name → theorem id) and proves each theorem fresh. Notes on fidelity to
the standing run parameters:

- The step budget has **no CLI flag** — the §5.2 vocabulary holds strategy *choices* only. The
  budget therefore comes from `verify/project.key`'s `\settings`
  (`MaximumNumberOfAutomaticApplications`, now the canonical **150000**). `KEY_MAX_STEPS`
  overrides it by patching a *temp copy* of `project.key` (alongside an absolute `\javaSource`);
  the canonical file is never modified.
- The per-contract proof-search timeout is `KEY_GUARD_S` seconds (default 120; `--timeout` wins
  over the file's `Timeout`). Expired searches are reported `timed_out` (exit 2), shown as open.
- Closed proofs are written to `verify/proofs/<theorem>.proof` (open proofs produce no file,
  stale files are removed before each run).

## Settings are the main lever (verified 2026-11-14)

key-cli takes settings **only from the load file** (`\settings`) plus its explicit
`--strategy-option`/`--settings-file` overrides. `verify/project.key` carries the full
canonical `\settings { ... }` block (mirroring a proof header KeY itself emits, including the
`"Strategy"` options). Impact on `growBucketArray` (a plain copy loop — a clean proxy):

| load file | open goals |
|---|---|
| `src/main/java` (in-code defaults) | 129 |
| `\settings` Choice-only (`javaSemantics`) | 74 |
| Choice-only `+assertions:off` | 56 |
| Choice-only `+reach:off` | 34 |
| **`verify/project.key` (full canonical incl. Strategy options)** | **4** |

The decisive parts are the **strategy options**: `QUANTIFIERS_NON_SPLITTING`,
`SPLITTING_DELAYED`, `CLASS_AXIOM_FREE`, `LOOP_SCOPE_INV_TACLET`, `METHOD_CONTRACT`.
Observed counter-effects: `QUANTIFIERS_NONE` → 50 goals; `CLASS_AXIOM_OFF` → 8; adding
`javaSemantics`/`reach:off` to the canonical profile → 34. So the exact canonical combination
is the sweet spot; do not "improve" one knob in isolation.

Parse/setup facts (verified): `\settings` must come **first** in the `.key` (before
`\javaSource`), must **not** end with `;`; a `\chooseContract` line must follow
`\javaSource "...";` for key-cli to enumerate contracts (14 found). Per `--config-dir`
(`~/.key` by default) KeY reads `proof-settings.json`; key-cli otherwise uses the load-file
settings and in-code defaults.

## Theorem table (honest status, `verify/project.key` settings, 2026-11-15)

Run: `KEY_MAX_STEPS=150000 KEY_GUARD_S=120 bash verify/verify.sh` → **6/14 closed**.

Two 2026-11-15 changes moved the closers:
- **Flat bucket arena** (`int[]` arena + `bucketStart`/`bucketCap`/`lens`; see spec §4): every array
  store is a primitive `int` write, so the `arrayStoreValid` WD goals that blocked both constructors
  and the bucket-growth helpers are gone.
- **WD-safe class invariant** (chain moved into operation contracts; see spec §4): KeY's
  class-invariant well-definedness check cannot discharge the nested element read
  `bucketData[bucketStart[b]+j]`, so keeping the element/pivot chain in the public invariant blocked
  *every* contract (even `size`/`isEmpty`). With the memory-safety/bookkeeping invariant only,
  `size`/`isEmpty`/`growPivotCapacity`/`growBucketCapacity` close again.

| # | Theorem | Contract | Status |
|---|---------|----------|--------|
| T5 | ctor seeded | `QuickHeap::QuickHeap(long)` | ✅ closed |
| T5 | ctor default | `QuickHeap::QuickHeap()` | ✅ closed |
| T6 | `size()` | `QuickHeap::size` | ✅ closed |
| T6 | `isEmpty()` | `QuickHeap::isEmpty` | ✅ closed |
| H3 | `growPivotCapacity()` | `QuickHeap::growPivotCapacity` | ✅ closed |
| H3 | `growBucketCapacity()` | `QuickHeap::growBucketCapacity()` | ✅ closed |
| T1 | `randomIndex(int)` | `QuickHeap::randomIndex(int)` | ❌ open (contract-WD null-case goals) |
| H1 | `classify(int)` | `QuickHeap::classify(int)` | ❌ open (1 goal; contract-WD + binary-search ensures) |
| T2 | `partition` | `QuickHeap::partition([I,int,int,[I)` | ❌ open (multiset `\sum`) |
| T3 | `push(int)` | `QuickHeap::push(int)` | ❌ open (multiset `\sum`, > 120 s) |
| H2 | `appendToBucket` | `QuickHeap::appendToBucket(int,int)` | ❌ open (multiset `\sum`, > 120 s) |
| H3 | `growBucketArray(int)` | `QuickHeap::growBucketArray(int)` | ❌ open (arena-rebuild content preservation, > 120 s) |
| T4a | `pop()` (structure) | `QuickHeap::pop()` | ❌ open (invariant + `\sum`) |
| — | `drainBottom()` (helper) | `QuickHeap::drainBottom()` | ❌ open (invariant + `\sum`, > 120 s) |

Timings at 120 s guard: constructors ~16–24 s, `size`/`isEmpty` ~4 s, `growPivotCapacity` ~25 s,
`growBucketCapacity` ~80 s. The open heavy rows exceed 120 s at `KEY_MAX_STEPS=150000` (marked
`exit 124` = timeout) or finish with residual goals (marked `exit 1`).

"Open" rows were also probed with tactic scripts (`oss`, `simp-heap`, `simp-int`, `simp-upd`,
`symbex`, `tryclose`, `autopilot`, `smt`) and with Z3 (verdicts on the residual WD-class goals are
spurious counterexamples — `arrayStoreValid`/`created`/heap-select are uninterpreted in KeY's SMT
translation). A per-theorem script `verify/scripts/<theorem>.pscript` is automatically used by
`verify.sh` when present.

### Light theorems `randomIndex` / `classify` — blocked by KeY contract-WD null-case (2026-11-15)

Both were targeted first: `classify` (1 residual goal) and `randomIndex` (8 residual goals) finish
fast but never close under any lever tried. Their residuals are all the same shape — a succedent
disjunction

```
bucketStart = null  ∨  bucketData = null  ∨  bucketCap = null  ∨  lens = null  ∨  pivots = null  ∨  self = null
```

whose antecedent carries `created(field) = TRUE` and all instantiated invariant facts, but **no
non-null fact** for any of the five arrays (KeY does not include the class-invariant `!= null`
conjuncts as hypotheses in these WD branches, and `created` does not imply non-null in the
calculus). The disjunction is logically false yet underivable, so auto-mode leaves it open.

Levers tried (each as a controlled variant, all neutral or worse):

| Lever | Result |
|-------|--------|
| `classify`: add a correct binary-search `loop_invariant` (lo ≤ hi ≤ np, prefix `> x`, `pivots[hi] <= x`, monotone pivots) | 1 goal → **32** null-case goals (same WD, now at loop-invariant boundaries) |
| `//@ non_null` on the five array fields | parsed, **inert** (not folded into WD) |
| `@helper` on `randomIndex`/`classify` | no change |
| explicit `requires pivots != null && np <= pivots.length` (`classify`) | no change |
| `assignable \everything` / omitted `assignable` (`randomIndex`) | no change |
| Invariant-strength bisection down to a minimal V5 invariant (nulls + counters + lengths + empty-definition) | `randomIndex` still **6** null-case goals; `size` closes |

Root cause is the same family as the `arrayStoreValid` limitation: KeY's contract-WD framework
generates heap-array null-checks it cannot discharge. `size`/`isEmpty`/`growPivotCapacity`/
`growBucketCapacity` close because their proofs route around these goals (finitely-created arrays,
`assignable \nothing`, per-element monotonicity); `randomIndex` (mutates `long state`, so the
post-state invariant WD is re-derived) and `classify` (its ensures reads `pivots[\result]`) do not.

**Status after the "normal contracts only" pass (2026-11-15).** Per project direction, the WD
obligations themselves are out of scope for now; the focus is the *normal* (functional) contract
proofs. Both light theorems are now **functionally complete** — every residual goal is a pure
`WD/null-case` null-refutation and none contain program/ensures content:

- `classify`: its `while` loop had no loop invariant (the one functional gap); it now has the
  correct binary-search invariant (`0 <= lo <= hi <= np`, prefix `pivots[i] > x`, `pivots[hi] <= x`
  when `hi < np`, monotone pivots). Residual: **32 goals, all WD/null-case**.
- `randomIndex`: residual **8 goals, all WD/null-case** (the LCG/jmod arithmetic is already in the
  antecedent). Zero non-WD residual goals.

Both thus close once the WD framework limitation is lifted (e.g. a future KeY release that carries
the needed non-null facts into WD branches).

**All open contracts re-verified at the 120 s budget (2026-11-15).** Residual goals were classified
(searched each open sequent for program/ensures content vs a pure `field = null` disjunction); every
open contract's residuals are **WD-only — zero functional goals**:

| contract | state at 120 s / 150k | residual goals | functional residuals |
|----------|------------------------|-----------------|----------------------|
| `pop` | open (exit 1) | 2 | 0 (functionally complete) |
| `classify` | open (exit 1) | 32 | 0 |
| `randomIndex` | open (exit 1) | 8 | 0 |
| `appendToBucket` | timeout (exit 124) | 75 (40k probe) | 0 |
| `drainBottom` | timeout (exit 124) | 388 (40k probe) | 0 |
| `growBucketArray` | timeout (exit 124) | 20 (40k probe) | 0 |
| `partition` | timeout (exit 124) | 189 (40k probe) | 0 |
| `push` | timeout (exit 124) | not reached in budget | — |

The timeouts are WD-goal blow-up (each case split spawns the same unprovable null-refutations);
they do not converge within 120 s at 40000–150000 steps. Functional work on the normal contracts is
complete wherever a residual set is reachable.

Candidates to unblock them (not yet tried): probe on KeY 3.1.0-dev; or restructure the invariant so
bucket contents are read only through an auxiliary summary (`bucket` min/max arrays) rather than
`bucketData[bucketStart[b]+j]`, leaving only simple `bucketStart[i]`-style reads in WD range.

## Soundness notes

- Closure is **always** `Proof.closed()` via key-cli's `KEY_RESULT` status; never `exit 0` of the
  raw jar and never "proof file exists".
- The gate re-proves from scratch per theorem (no replay of committed proofs), so a stale or
  hand-crafted `.proof` cannot pass. Saved proofs are a by-product of the run for `key-cli replay`
  auditing only.
- KeY's embedded version is 3.1.0-dev (key-cli). Deliberate deviations from the paper are listed
  in the design spec; proofs cover the deviations (e.g. empty-B′ branch ⇒ pivot removal).
- **Frames are exact** (2026-11-15 precision pass): no method uses `assignable \everything`.
  `push` = `size_, lens[*], bucketData, bucketData[*], bucketStart, bucketCap`;
  `pop`/`drainBottom`/`drainBottom`'s while-loop =
  `state, nb, np, size_, bucketData[*], bucketStart, bucketCap, lens, pivots, bucketStart[*],
  bucketCap[*], lens[*], pivots[*]` — exactly the counters, array references (reassigned by the
  grow helpers) and array contents the bodies touch. (`\everything` dates from the pre-flat
  `int[][]` layout, where `bucketData[*][*]` nested-star locsets NPE'd the JML translator.)
