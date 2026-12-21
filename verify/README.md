# verify/ — KeY verification pipeline (key-cli, bundles KeY 3.1.0-dev)

## Status of record (2026-12-21)

The authoritative contract table is
[`README.md` → Verification status](../README.md#verification-status-authoritative-2026-12-21).
**The full gate closes all 232 rows**, with Java's real integer semantics
(`intRules:javaSemantics`), with the `key-cli` build of 2026-12-21 and the JVM's default
identity hashes:
- all 24 `classic-*` rows: `ClassicQuickHeap` is fully verified;
- all 208 `QuickHeap` rows: since the re-specification over a ghost sequence (2026-12-18) and
  the merge of the `pop` chain (2026-12-20), `QuickHeap` is fully verified too, including the
  functional contracts of `push` and `pop`.

Every row with its runtime and proof statistics is listed in
[`docs/verification/contract-overview.md`](../docs/verification/contract-overview.md)
(regenerate with `python3 verify/overview.py`). Column 3 of `contracts.list` holds per-row
strategy overrides, and since 2026-12-20 also `MAX_STEPS=<n>` (step budget) and `XMX=<size>`
(JVM heap) for the few rows that need more.

> **Historical material below.** Most of the rest of this file documents the *earlier*
> `QuickHeap` specification (before 2026-12-18): the `\sum`-based multiset, the withdrawn
> taclet layer, residual-goal analyses. It is kept as a record of what did not work; it does not
> describe the current specification or status.

Since 2026-12-16 no row uses user taclets (see the WITHDRAWN trust-layer section below). This file
is the supporting evidence: CLI reference, settings findings, per-contract residual analysis, and
recorded KeY limitations. The `ClassicQuickHeap` specification and proof structure are explained
in [`docs/classic-quickheap-verification.md`](../docs/classic-quickheap-verification.md). The
goal-level evidence is in
[ClassicQuickHeap proof engineering](#classicquickheap-proof-engineering-2026-12-17) below.

The rest of this section and most of the file are about the `QuickHeap` (SimdQuickHeap) layout.

**Static-core spike (2026-12-14): NO-GO.** The static-core refactor was stopped at its Task 0
spike: the static methods left only the normal-form null disjunctions (not functional goals), but
the `bsum`/snapshot family did not close and the arithmetic facts did not close without the custom
trusted layer. It did not change the 7/14 heap status; the later `splitSizeAt`/`splitCountAt`
lemmas bring the gate to 9/16. See
[`docs/superpowers/specs/2026-12-14-static-core-spike-result.md`](../docs/superpowers/specs/2026-12-14-static-core-spike-result.md).

**Normal-form reading (2026-12-14).** The `==> field = null` disjunctions in `classify`/`pop` are
the **normal form of the assumed branch hypothesis** `field != null`; they are assumed, not
functional proof obligations. The gate still reports them open mechanically; the functional gaps
are the `\sum`/array-content rows. This supersedes the earlier "diagnostic, not proof" wording.

**Per-method audit of what is not proved:**
[`docs/verification/unproven-clauses.md`](../docs/verification/unproven-clauses.md) quotes every
postcondition and invariant conjunct of every row and labels it PROVED, NORMAL FORM, FUNCTIONAL,
or NOT SPECIFIED. That file is the reference for what the open `QuickHeap` rows leave unproved.

**Counts and timings below are samples, not status.** Residual goal counts depend on the KeY
build, the `\settings` profile, `KEY_MAX_STEPS`, and `KEY_GUARD_S`; the same contract has been
observed at different counts in different runs (for example `classify` at 4 and 32,
`appendToBucket` at 75/120/173/237, `partition` at 176/189/567, `growBucketArray` at 4 and 20).
These samples are diagnostics only. The gate is the `KEY_RESULT` line and exit status of
`bash verify/verify.sh`; nothing else marks a contract closed.

## Pinned tool (2026-12-21)

| Role | Artifact |
|---|---|
| Prover driver | `verify/tools/key-cli/key-cli.jar` (committed; local build of `docs/keY-interface-requirements.md`) |
| Bundled KeY | 3.1.0-dev (`de/uka/ilkd/key/util/version` inside the jar) |
| Gate | `KEY_RESULT` `status: "closed"` ⇔ KeY `Proof.closed()`; exit 0 closed / 1 open / 2 timed_out / 3 error |
| Requires | JDK 17+ |

### Provenance and trust (key-cli)

The gate depends on a single opaque binary. Its provenance is recorded here so a replacement is
detectable:

| Property | Value |
|---|---|
| Path | `verify/tools/key-cli/key-cli.jar` |
| Size | 16,042,339 bytes |
| SHA-256 | `ebfe1d7604353058633cb784a65fe14b433eacec90bd0c5bd50feb18fc1650d8` |
| `Main-Class` | `org.key_project.key.cli.Main` |
| Bundled engine | KeY 3.1.0-dev |
| Source / build | **Not in this repository**; `shadowJar` of the KeY module `key.cli`, KeY commit `5d762c6eca` (2026-12-21) |

Check the committed blob with:

```bash
sha256sum verify/tools/key-cli/key-cli.jar
# ebfe1d7604353058633cb784a65fe14b433eacec90bd0c5bd50feb18fc1650d8  verify/tools/key-cli/key-cli.jar
```

The previous build (15,752,341 bytes, SHA-256 `730da0af…df0b6`, 2026-12-14) closed every row
only with a constant JVM identity hash; it was replaced on 2026-12-21.

Because the source and build are absent, the binary cannot be audited from this checkout: every
verification result is only as trustworthy as this jar. If it is rebuilt or replaced, update the
size/hash above and re-run the gate. Do not treat the hash as a signature — it detects accidental
drift, not a malicious replacement.

**Historical driver.** The earlier key-citool driver
(`verify/tools/key-citool-1.7.0/key-citool-1.7.0-all.jar`, KeY 3.0.0-rc,
github.com/wadoon/key-citool) is **not present in this repository** and `verify/tools/` contains
only `key-cli/`. It was retired on 2026-11-21; statements below that cite citool-era runs are
historical evidence, not the current toolchain. Proofs saved by key-cli
(`verify/proofs/<theorem>.proof.gz` (gzipped): closed proofs, and partial proofs for open contracts via
`--save-partial`) can be re-checked with `key-cli replay`.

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
- A proof is written to `verify/proofs/<theorem>.proof.gz` (gzipped) for every row: the closed proof for a
  closed contract, and a partial proof (header `// KEY_PROOF_STATUS open <n>`, via `--save-partial`)
  for an open one. Stale files are removed before each run; the directory is git-ignored.

## Settings are the main lever (verified 2026-11-14; counts are samples)

key-cli takes settings **only from the load file** (`\settings`) plus its explicit
`--strategy-option`/`--settings-file` overrides. `verify/project.key` carries the full
canonical `\settings { ... }` block (mirroring a proof header KeY itself emits, including the
`"Strategy"` options). Impact on `growBucketArray` (a plain copy loop — a clean proxy; the
open-goal counts are one sample each, useful only for comparison):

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

**`mergeGenerateIsWeakeningGoal` (measured 2026-12-14): keep it `off`.** The canonical profile
sets `mergeGenerateIsWeakeningGoal:off`; turning it `on` was tested on the two most
branch-multiplied rows and is not a win: `push` 96 → 95 goals, `appendToBucket` 22 → **26**
(worse). The duplication behind `push` (one obligation shape repeated 84×) therefore does not
come from that option.

**The residual rows are not budget-starved (measured 2026-12-14).** `appendToBucket` with
`--timeout 600000` and `-Xmx6g` stops by itself after **169 s** with status `open` — the prover
saturates. Raising `KEY_GUARD_S` will not close them. The blockers are two engine gaps
(`\sum` congruence over pointwise-equal array replacement, and anonymous-heap identification for
`assignable \nothing` methods); the evidence and the six measured placement variants are in
[`docs/verification/unproven-clauses.md` → §14](../docs/verification/unproven-clauses.md).

## Lemma / trust layer (user taclets, 2026-11-21) — WITHDRAWN 2026-12-16

> **Withdrawn: unsound.** `jmod_ge_zero` is false for negative `x` (KeY's `jmod` is Java `%`,
> see `jmod(-a,d) = -jmod(a,d)` in KeY's `intDiv.key`), and `unsigned_shift_non_negative` is
> false for shift distance 0. With the layer loaded KeY closed the false contract
> `requires -3 < x && x < 0; ensures x % 3 >= 0`. The `\rules` block has been deleted from
> `verify/project.key`; `randomIndex` now closes without it (see the top-level README, "Sound
> gate"). The text below is kept as history only.

The residual goals of the open contracts are KeY-internal fragments the automatic strategy cannot
discharge (root-cause deep dive below). Two families matter: **arithmetic refutations**
(`jmod(x,m) >= m`, `jmod(x,m) <= -1`, `jdiv(...) >= ...`) and the post-symbex **null-disjunction
goal shape** (`field = null ∨ … ∨ self = null`). `verify/project.key` now carries a
problem-specific **arithmetic** taclet layer; it closes `randomIndex` and shrinks `classify`.

**Mechanism (important).** Rules in a `.key` `\rules { … }` block are only applied automatically if
they belong to a **rule set** — the automated rule index filters on "has a rule set"
(`AnyRuleSetTacletFilter`), and rules without `\heuristics` land in the interactive index and never
fire under auto-mode. Problem taclets therefore use the built-in user set `userTaclets1`, and the
strategy option in `\settings` must enable it:

```
"USER_TACLETS_OPTIONS_KEY1" : "USER_TACLETS_HIGH"
```

(`USER_TACLETS_OFF` is the default — the rules then load but stay inert. This is the documented KeY
route: "problem-specific taclets … have to contain `\heuristics(userTaclets1)`".) A recall detail:
a **formula**-constant in `\replacewith` is lowercase `false`; uppercase `FALSE` is the boolean
*term* and gives a sort error when used as a sequent formula.

**The lemmas (standard arithmetic truths, trusted — not re-proved inside this pipeline):**

| rule(s) | statement |
|---|---|
| `jmod_ge_zero` | `m ≥ 1 → 0 ≤ jmod(x,m)` |
| `jmod_lt_m` | `x ≥ 0 ∧ m ≥ 1 → jmod(x,m) < m` |
| `jdiv_ge_zero` / `jdiv_le_num` | `x ≥ 0 ∧ m ≥ 1 → 0 ≤ jdiv(x,m) ≤ x` |
| `jdiv_lt_num` | `x ≥ 1 ∧ m ≥ 2 → jdiv(x,m) < x` |
| `unsigned_shift_non_negative` | `0 ≤ javaUnsignedShiftRightLong(x,n)` — **see trust gap below** |

**Trust gap: `unsigned_shift_non_negative` is unguarded.** The rule as written claims
`0 ≤ javaUnsignedShiftRightLong(x,n)` for every shift count `n`, which is false in general: Java
masks a `long` shift distance to 6 bits, so `x >>> 0` is `x`, which can be negative (the result is
non-negative only for `1 <= n && n <= 63`). The in-tree proof uses only `state >>> 33`, so
`randomIndex`'s result is unaffected, but the rule is unsound as a general lemma. Follow-up for the
verification work (not done here, and requires editing `verify/project.key`): add the guard
`1 <= n && n <= 63`, or replace the general rule with a use-specific instance for the literal
shift count.

They are attached with `\find(<term>) \add(<fact> ==>)`, i.e. KeY's own `jmod_NumPos` lemma shape
(`\add` a true fact when the term occurs). They are what makes `randomIndex` close: its residuals
carry `jmod(x,len) ≥ len` **in the antecedent**, and the range facts make that antecedent
inconsistent, which closes the branch (`closeFalse`) regardless of the leftover null disjunction.

**The null-case reading is a diagnostic, not a proof.** A saved partial proof's residual for
`classify`/`pop` has `created(...) = TRUE`, `wellFormed(heap)`, and bookkeeping-invariant facts in
the antecedent, and a succedent `bucketStart = null ∨ … ∨ self = null`; the non-null hypotheses
`field ≠ null` are not visibly in the antecedent. One can *interpret* that succedent as the normal
form of an assumed non-null branch (sequent identity `Γ ⊢ A ⟺ Γ, ¬A ⊢`); this is the reading
implemented by the `GoalViewer` heuristic and modelled in the Lean file, but it is **not a KeY
proof**. In particular the Lean `residual_no_null` theorem assumes the six non-null hypotheses and
then proves the disjunction false, so it does not close the actual residual. These goals are
therefore recorded as **open**, not as discharged null-safety side conditions; that does not by
itself mean they are functional bugs. (An earlier experiment that added the class invariant's
non-null conjuncts as non-null rewrite rules was removed: it did not change this reading and only
added rule-application bloat.) See the deep dive below for the arithmetic-refutation family that
the lemma layer does address.

## Residual clause map (2026-11-22)

On the standard `Java Profile` this gate generates **no WD (well-definedness) proof obligations** —
the bundled `key-cli.jar` does not even contain the `WdProfile`/`WellDefinednessCheck` classes. The
"WD/null-case" label for the residuals is our `GoalViewer`'s heuristic (it tags any succedent
containing "null"); it is a classification, not a proof. The table below reports origin labels from
one sample, not discharged obligations:

| contract | residual goals (one sample) | non-null origin labels (sample) | unproven clause(s) (measured origins; open unless stated) |
|---|---|---|---|
| `classify` | 4 (this sample; 32 in another) | — | **open null-disjunction goal**; no functional origin label in this sample, but the null-hygiene reading is diagnostic only (see above) |
| `pop` | 2 (≤120 k steps) | — | **open null-disjunction goal**; no functional origin label in this sample, same caveat |
| `appendToBucket` | 120 (this sample; 75–237 in others) | 115 | `ensures` **line 444** (append-content: `bucketData[bucketStart[b]+old(lens[b])] == x`), with 442/443/445/447/449 in play; invariant line 56 in the background |
| `growBucketArray` | 20 | 15 | `ensures` **lines 475, 477, 479, 480, 483, 485** (capacity, other-cap, lens unchanged, bounds, separation, content preservation); loop invariants 493/504/516 |
| `partition` | 176 (this sample; 189–567 in others) | 171 | `ensures` **642, 643, 644, 645, 649** (bounds, split order, multiset, pivot-min case); loop invariants 656/668 |
| `drainBottom` | 388 | 383 | postcondition block `ensures` **220–241** (incl. `size_ = Σ lens`, element/pivot chain); `requires` 197 |
| `push` | not sampled (GoalViewer timeout) | — | `ensures` 154–163 (size + multiset preservation) — spec-inferred |

All rows except `push` are attributed from residual **origin labels** (GoalViewer; note the counts
come from sampled runs at 40 k/120 k steps on key-citool 3.0.0-rc, so they are sample-dependent —
the key-cli gate is authoritative for closed/open). `push` is spec-inferred (GoalViewer did not
finish). The null-deref split is printed as a **succedent** disjunction
`select<int[]>(heap,self,#f)=null ∨ … ∨ self=null`. The normal-form reading (`Γ ⊢ A ⟺ Γ, ¬A ⊢`)
would turn it into the branch hypotheses `field ≠ null ∧ … ∧ self ≠ null`, but those hypotheses
are not visibly present in the saved residual; the reading is a diagnostic interpretation, not a
proof, so the goal remains open.

`classify`'s *Index Out of Bounds* branch for `pivots[mid]` was closed by carrying
`np <= pivots.length` in the loop invariant (the class invariant gives `pivots.length >= np`) and adding the test assertion
`//@ assert lo <= mid && mid < hi && mid < pivots.length;` (both discharged); the four remaining
`classify` goals in this sample carry the null-disjunction shape (classification, not discharge).

`verify/lean/QuickHeapResiduals.lean` (Lean 3, compiles with the core library only) is an
explanatory model of the reading, **not** a proof of the KeY residual:

- `residual_no_null` — a tautology: the succedent is false **if** one *assumes* the six non-null
  hypotheses. It does not establish that those hypotheses are in the KeY antecedent, so it does
  not close the actual residual;
- `succedent_null_is_antecedent_nonnull` — the definitional identity `f ≠ none = ¬(f = none)`; it
  records the normal-form reading, not a proof of the residual;
- `jmod_ge_zero` / `jmod_lt_m` / `jdiv_ge_zero` / `jdiv_le_self` / `jdiv_lt_self` — the trusted
  arithmetic lemma layer, proved over `ℕ` (faithful because the KeY lemmas are guarded by
  `x ≥ 0 ∧ m ≥ 1`).

## Theorem table

The status of record is the table in
[`README.md` → Verification status](../README.md#verification-status-authoritative-2026-12-14):
7/14 closed. It is not duplicated here because duplicated tables drift. The subsections below
record the experiments that led to that status; the goal counts are samples.

### Attempted and rejected: `bsum` (`\sum`) lemma layer (2026-11-21)

The six remaining mutator contracts (`push`, `appendToBucket`, `partition`, `pop`,
`growBucketArray`, `drainBottom`) carry `bsum` obligations. KeY ships the core `bsum` lemmas
(`bsum_def`, `bsum_induction_upper/lower`, `bsum_num_of_bounds`) **without `\heuristics`**, so —
exactly like the `jmod` rules — they are excluded from automated application by
`AnyRuleSetTacletFilter`. Re-declaring them as `userTaclets1` was tested:

| setup | `pop` | `appendToBucket` |
|---|---|---|
| baseline | open (many residuals) | open (237 goals) |
| `bsum_def` + inductions, HIGH | 1 goal but **timed_out** | — |
| `bsum_def` only, 600 k steps / 240 s | still 1 goal, timed_out | — |
| terminating bound/empty `\add` lemmas only | **566** goals | **173** goals |

`bsum_def` is non-terminating on symbolic bounds (`bsum(0,nb,·) → bsum(0,nb-1,·)`); the terminating
subset bloats instead. `pop` reaches a single goal, but it has the null-disjunction shape (below).

Dropping the `size_ == (\sum int b; 0<=b<nb; lens[b])` invariant conjunct (a scratch spec probe) did
not help either — `pop` 11→628 goals, `appendToBucket` 237→203, `push`/`drainBottom` 109/529 —
because `size_` then loses its sum support.

**Conclusion.** The remaining 7 are *not* closable by a lemma layer on the stock KeY 3.1.0-dev:
`classify` (and `pop`'s last goal) are the contract-WD null-hygiene wall (needs the engine to
propagate the invariant's `!= null` conjuncts), and the `\sum`/array-content contracts additionally
need explicit loop invariants plus split/content lemmas (substantial proof engineering). The gate
therefore stays at 7/14 with the arithmetic lemma layer.

Run: `KEY_MAX_STEPS=150000 KEY_GUARD_S=120 bash verify/verify.sh` (key-cli, KeY 3.1.0-dev) →
**7/14 closed**. The arithmetic lemma layer (above) closes `randomIndex` on top of the previous 6;
every previously closed theorem remains closed (and several run faster with the current engine).

Two 2026-11-15 changes moved the closers:
- **Flat bucket arena** (`int[]` arena + `bucketStart`/`bucketCap`/`lens`; see spec §4): every array
  store is a primitive `int` write, so the `arrayStoreValid` WD goals that blocked both constructors
  and the bucket-growth helpers are gone.
- **WD-safe class invariant** (chain moved into operation contracts; see spec §4): KeY's
  class-invariant well-definedness check cannot discharge the nested element read
  `bucketData[bucketStart[b]+j]`, so keeping the element/pivot chain in the public invariant blocked
  *every* contract (even `size`/`isEmpty`). With the memory-safety/bookkeeping invariant only,
  `size`/`isEmpty`/`growPivotCapacity`/`growBucketCapacity` close again.

The closed/open split recorded at the end of these experiments is: closed — both constructors,
`size`, `isEmpty`, `growPivotCapacity`, `growBucketCapacity`, `randomIndex`; open — `classify`,
`push`, `appendToBucket`, `partition`, `growBucketArray`, `drainBottom`, `pop`. The earlier
per-theorem time table has been removed: times depend on machine, engine build, and budget, and
the run summary in `README.md` is the only status of record. Exhausting the *step* budget is
reported as a normal `open`; only wall-clock expiry is `timed_out`.

"Open" rows were also probed (citool era) with tactic scripts (`oss`, `simp-heap`, `simp-int`,
`simp-upd`, `symbex`, `tryclose`, `autopilot`, `smt`) and with Z3 (verdicts on the residual
null-shaped goals are spurious counterexamples — `arrayStoreValid`/`created`/heap-select are
uninterpreted in KeY's SMT translation). key-cli does not consume those scripts; its `script`
subcommand expects the §7.1 format of `docs/keY-interface-requirements.md` (`verify/scripts/`
holds no per-theorem scripts).

### Light theorems `randomIndex` / `classify` — residual null-disjunction goals (2026-11-15)

> **Update 2026-11-21.** `randomIndex` now **closes** (3 s) via the arithmetic lemma layer above:
> `jmod`/`jdiv` range facts make its residual antecedents inconsistent. `classify` is down to
> **4** residuals (from 19) in that sample — the arithmetic part of its branch is now closed, but
> the remaining goals have the null-disjunction shape. The null-hygiene reading is a diagnostic
> interpretation (GoalViewer heuristic / normal-form argument), not a proof: the cited non-null
> facts are not visibly in the saved antecedent, so these goals remain open.

Both were targeted first: `classify` (1 residual goal) and `randomIndex` (8 residual goals) finish
fast but never close under any lever tried. Their residuals are all the same shape — a succedent
disjunction

```
bucketStart = null  ∨  bucketData = null  ∨  bucketCap = null  ∨  lens = null  ∨  pivots = null  ∨  self = null
```

whose antecedent carries `created(field) = TRUE` and instantiated invariant facts, but **no
visibly non-null fact** for any of the five arrays (`created` does not imply non-null in the
calculus). Under *assumed* non-nullness the disjunction would be trivially false, but that
assumption is not visibly in the sequent, so the goal stays open. Whether it is pure null hygiene
or conceals a functional obligation is not established by this evidence.

Levers tried (each as a controlled variant, all neutral or worse):

| Lever | Result |
|-------|--------|
| `classify`: add a correct binary-search `loop_invariant` (lo ≤ hi ≤ np, prefix `> x`, `pivots[hi] <= x`, monotone pivots) | 1 goal → **32** null-shaped goals (same shape, now at loop-invariant boundaries) |
| `//@ non_null` on the five array fields | parsed, **inert** (not folded into WD) |
| `@helper` on `randomIndex`/`classify` | no change |
| explicit `requires pivots != null && np <= pivots.length` (`classify`) | no change |
| `assignable \everything` / omitted `assignable` (`randomIndex`) | no change |
| Invariant-strength bisection down to a minimal V5 invariant (nulls + counters + lengths + empty-definition) | `randomIndex` still **6** null-shaped goals; `size` closes |

One hypothesis (not established by this evidence) is that the goals are in the same family as the
`arrayStoreValid` limitation: KeY's contract-WD framework may generate heap-array null-checks it
cannot discharge. `size`/`isEmpty`/`growPivotCapacity`/
`growBucketCapacity` close because their proofs route around these goals (finitely-created arrays,
`assignable \nothing`, per-element monotonicity); `randomIndex` (mutates `long state`, so the
post-state invariant WD is re-derived) and `classify` (its ensures reads `pivots[\result]`) do not.

**Status after the "normal contracts only" pass (2026-11-15; diagnostic only).** Per project
direction, the WD obligations were set aside and the focus moved to the *normal* spec contracts.
The pass observed that the reachable residuals for the light theorems have a null-disjunction
shape, but the null-hygiene reading is a diagnostic interpretation, not a proof; the pass did not
discharge them. (`randomIndex` was closed later by the arithmetic lemma layer; `classify` remains
open.) Residual counts are samples:

- `classify`: its `while` loop had no loop invariant; it now has the correct binary-search
  invariant (`0 <= lo <= hi <= np`, prefix `pivots[i] > x`, `pivots[hi] <= x` when `hi < np`,
  monotone pivots). Residual: **32 goals at the canonical 150000 steps on both engines** (the 19
  observed under key-cli was at the file's earlier 10000-step setting), null-disjunction shaped
  by classification — not discharged.
- `randomIndex`: before the arithmetic layer closed it, a sample showed **8 goals of the same
  shape** (the LCG/jmod arithmetic was already in the antecedent). It was the arithmetic layer,
  not null reasoning, that closed it.

The arithmetic layer closed `randomIndex`; `classify` remains open, so no "functional completion"
is claimed here.

**All open contracts re-checked under key-cli at the 120 s budget (2026-11-21; counts are
samples).** Residual goal counts at `KEY_MAX_STEPS=150000`, measured with `--print-open-goals` on
the canonical settings.
Formula-level null-shape classification is from the 2026-11-15 citool (3.0.0-rc) probes below —
counts for `pop`/`classify`/`randomIndex` are identical across engines, and `appendToBucket`/
`partition` grow only through step-budget-dependent case splits; key-cli itself prints goal
*position paths*, not formulas, so a fresh literal reclassification is not possible on its output.

| contract | state at 120 s / 150k (sample) | residual goals (sample) | classification (heuristic, all open) |
|----------|------------------------|-----------------|----------------|
| `pop` | open (20 s) | 2 | open null-disjunction goal; null-hygiene reading diagnostic only |
| `classify` | open (14 s) | 32 | open null-disjunction goal; null-hygiene reading diagnostic only |
| `randomIndex` | open (8 s) | 8 | null-disjunction shaped; later closed by the arithmetic lemma layer |
| `appendToBucket` | open (72 s) | 237 | functional `\sum`/array-content obligations (cf. 75 at a 40k citool probe) |
| `partition` | open (101 s) | 567 | functional `\sum`/array-content obligations (cf. 189 at a 40k citool probe) |
| `drainBottom` | timed_out (120 s) | not reached in budget | — |
| `growBucketArray` | timed_out (120 s) | not reached in budget | — |
| `push` | timed_out (120 s) | not reached in budget | — |

The finishing rows' sampled residuals have a null-disjunction shape, but that is a classification,
not evidence that the goals are discharged. The diverging rows also spawn the same shape and do not
converge within 120 s at 40000–150000 steps. No row in this table is closed by this analysis.

The KeY 3.1.0-dev probe (2026-11-21, via key-cli) shows the same null-shaped residuals —
`classify` 32 goals and `randomIndex` 8, unchanged from 3.0.0-rc at the canonical 150000 steps; the
heavy rows still diverge past the budget. The one remaining
structural candidate is to restructure the invariant so bucket contents are read only through an
auxiliary summary (`bucket` min/max arrays) rather than `bucketData[bucketStart[b]+j]`, leaving
only simple `bucketStart[i]`-style reads in WD range.

## Deep dive 2026-11-21 — root cause and closing recipes

Goal: close the remaining 8 theorems. Result: the open goals of *every* theorem trace to a small set
of KeY-internal fragments, and the only patterns that demonstrably close are **static, pure,
exact-ensures** contracts. Detailed reproduce-probes (minimal classes, one knob at a time, key-cli
3.1.0-dev + citool cross-checks) all on record in this section.

**Mechanism (proof-trace backed).** After symbolic execution, every non-static method proof applies
`Class_invariant_axiom_for_*` and then `onlyCreatedObjectsAreReferenced` + `replace_known_right`,
which derive goals of the shape

```
created(self.f) = TRUE, wellFormed(heap), exactInstance(self), … ==>
    self.a = null ∨ self.b = null ∨ … ∨ self.pivots = null ∨ self = null
```

i.e. the "null happens" branches must be refuted. Nothing in the context refutes them: `$created`
holds for `null` in this logic, so `created(x)=TRUE` does **not** imply `x != null`, and KeY does
not carry class-invariant `!= null` conjuncts, explicit `requires`, `//@ non_null`, or `@helper`
into these branches (each tried; see probes). Closed proofs (e.g. `growPivotCapacity`) fire the
same rule but refute the branches from facts their branch contexts happen to carry.

**What actually triggers the split.** Mini-repro model (class with `long state; int[] a..e`, draw
`return len % 2`): every goal-count is against the same kernel:

| variant | open goals |
|---|---|
| instance method, `assignable \nothing`, `ensures \result == 0`, body `return 0` | 0 ✅ |
| instance method, `assignable \nothing`, bounded `ensures 0 <= \result && \result < 2` | 2 |
| instance method, `assignable state`, exact ensures, mutation | 2 (cast WD: `(int)` range) |
| `non_null` on all fields / explicit non-null `requires` / `@helper` / emptied class invariant | no change |
| static method, exact ensures `\result == s % len`, `0 <= s` | 0 ✅ |
| static method, bounded ensures (range), `0 <= s` | 2 (jmod-range refutations) |
| static method, `Math.floorMod` | error (not modeled) |

Second class of residuals: **jmod-range refutation**. A bounded ensures on a computed value makes
the prover refute `jmod(s,len) >= len` and `jmod(s,len) <= -1` (the "ensures fails" branches) —
pure integer obligations that auto-mode cannot discharge in this engine, on either 3.0.0-rc or
3.1.0-dev (identical on both). Spec-side `>>>` is never expanded (stays `javaUnsignedShiftRightLong`
uninterpreted), and spec `%` translates to `jmod` (mathematical), so a wrapping-Java body cannot be
matched by an exact bigint spec.

**Closing recipe (validated).** (1) take the draw fully out of the heap: static, `@pure`, no
`assignable`; (2) state the `ensures` as the *exact* expression of the body (no bounded form);
(3) keep operands non-negative so Java `%` ≡ `jmod`. That closes the method itself. It was not
adopted because it changes the PRNG (bounded-state LCG, dropping the paper's "upper 31 bits" draw)
and still leaves the *caller*-side range facts (`0 <= pidx < len`) unprovable (jmod-range family).

**Net:** without additional help the remaining theorems cannot be closed. The **2026-11-21 lemma
layer** (see the section above) supplies the jmod/jdiv range facts, plus a use-specific
unsigned-shift instance (the general rule as written is unguarded — see the trust gap above); it
closes `randomIndex` (7/14) and cuts `classify` to 4 residuals in that sample (32 in another).
`classify` and `pop` still leave an open null-disjunction goal; treating it as null hygiene is a
diagnostic interpretation, not a proof, so those rows remain open. The `\sum` / array-content
obligations of the bucket mutators would need dedicated summation-update lemmas.

## ClassicQuickHeap proof engineering (2026-12-17)

Each technique below was introduced because a specific open goal showed it was needed. The
technique summary is in
[`docs/classic-quickheap-verification.md`](../docs/classic-quickheap-verification.md) §4.

| Symptom in the open goal | Cause | Fix |
|--------------------------|-------|-----|
| `pop` ran 100 s with only about 1 800 rule applications; one open goal was 258 MB of nested `\if(lt(1, ... seqLen(...)))` | `\dl_seqSub(elems, 1, elems.length)` (self-referential length) expanded without bound | define the new contents as `(\seq_def int q; first + 1; last; a[q])`, and prove the step in a separate `removeMin` |
| `contentsAsSeq`: `(int)elems[i] = l_0 * 4294967296 + a[...]` | JML `(int)` cast of a `\bigint` wraps modulo 2³² | never use `(int)` in specs; use `(\bigint)` (minimality in `pop`) or no cast |
| `\result <= elems[i]`: KeY type error | comparing `int` with `any` | `\result <= (\bigint) elems[i]` |
| `partition` stuck on `(int) elems@after[i] >= 1 + a[s[k]]` next to `elems@after[i] = a[i]` | KeY rewrote `a[i]@heapAfter` into the cast form `int::cast(any::seqGet)`; the typed form `int::seqGet` never met it | state the coupling in both forms, `(\bigint) elems[q-first] == a[q] && elems[q-first] == a[q]` |
| `partition` (loop inside, 12+ goals under every strategy, including `QUANTIFIERS_INSTANTIATE`) | the two-variable pivot-ordering quantifier had to be instantiated under the loop's anonymised heap | loop moved into the `helper` method `lomuto`, with a local spec; `partition` is straight-line and closes in about 60 s |
| `siftStep` goals of the form `s[j_0] = s[k], j_0 != k` and ordering at `sp + 1` | NON_SPLITTING will not split `j_0 < k` / `j_0 > k`, nor find instance `(j_0, sp + 1)` | lemmas `pivotsDistinct(k)` and `orderAt(i, pos)`; each closes in about 1 s |
| `sift` loop preservation: post of `siftStep` holds the needed quantifier, but trigger terms differ (`heapAfter_siftStep` vs `anon_heap_siftStep`) | `selectOfAnon` is in `semantics_blasting`, never applied automatically, so selects under quantifiers stay un-simplified | wrap the loop invariant in model predicates `coupled()` / `siftInv(k, pos, x)`; step post and loop invariant become identical atoms |
| `sift` exit (same trigger mismatch, now under `anon_heap_LOOP`) | as above | lemma `siftDone` (single heap) ensures `\invariant_for(this)`; `sift` passes that atom on, and `CLASS_AXIOM_DELAYED` keeps it folded |
| `push` grow branch: `(self.a@anon_heap_grow).$created` splits | the frame of `push` (`a[*]` of the *old* array) cannot cover writes to the new arrays | `grow` ensures `\fresh(a) && \fresh(s)` |

**Model methods.** KeY 3.1.0-dev supports JML `model` methods with bodies
(`private model boolean p(...) { return ...; }`).
- Arguments computed in JML are `\bigint`, so a parameter that receives `k + 1` must be declared
  `\bigint`.
- A separate `accessible p(int i): ...` clause does not parse; without one the dependency
  defaults to everything, which these proofs do not need.
- Each model method also gets a `model_behavior` well-definedness contract, which is in the gate.

**Java integer semantics (2026-12-17).** `verify/project.key` uses `intRules:javaSemantics`.
Under it every `\forall int` carries an `int`-range guard, and `k + 1` in code becomes a wrapping
addition. Two consequences:
- `QUANTIFIERS_NON_SPLITTING` skips instances whose range guard needs arithmetic. That is why
  `contentsAsSeq` and `removeMin` now need `..._WITH_PROGS`, and `pushPivot` needs DEL+WP.
- The sift loop computes `k1 = k + 1` once and passes it to `siftStep`, whose post speaks about
  `siftInv(k1, ...)`. Otherwise the step's `siftInv(k + 1, ...)` (mathematical) and the loop's
  `siftInv(k', ...)` (wrapping) are different atoms.

Under `arithmeticSemanticsCheckingOF` (no-overflow obligations), `randomIndex` cannot close by
design: its LCG relies on `long` wrap-around.

**Strategy profile.** The base profile (`QUANTIFIERS_NON_SPLITTING`, `CLASS_AXIOM_FREE`) closes
most rows. `CLASS_AXIOM_DELAYED` is needed where `\invariant_for` must pass through calls or loops
(`pop`, `sift`, `push`). `QUANTIFIERS_NON_SPLITTING_WITH_PROGS` is needed where pre-state
quantifiers must be instantiated with terms from program code (`lomuto`, `grow`, `pushPivot`, the
lemmas). `QUANTIFIERS_INSTANTIATE` was never better.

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
