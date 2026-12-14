# Static-core verification spike — no-go result

**Date:** 2026-12-14
**Decision:** **NO-GO.** The static-core approach was stopped at Task 0; Tasks 1–9 were not
started, and the verification branch has no commits. The honest heap gate remains **7/14**;
the later `splitSizeAt`/`splitCountAt` bsum-split lemmas bring the current gate to **9/16**.
**Design:** [`2026-12-14-static-core-verification-design.md`](2026-12-14-static-core-verification-design.md)
**Plan:** [`../plans/2026-12-14-static-core-verification.md`](../plans/2026-12-14-static-core-verification.md)

**Normal-form correction (2026-12-14).** The `==> field = null` / six-field disjunctions are
the **normal form of the assumed branch hypothesis** `field != null`; they are not functional
proof obligations. The static-core no-go therefore rests on the `\sum`/snapshot and arithmetic
criteria, **not** on the null parameter disjunctions. The `classify`/`pop` residuals are
normal-form side conditions; the mutator residuals additionally carry the real `bsum`/content
obligations.

This file archives the throwaway spike's result. The spike source, load file, and logs were
throwaway evidence under `/home/local/weigl/oc-trees/quickheap-spike`; nothing from it is merged.

---

# Static-core spike — RESULT (Task 0, go/no-go)

**Decision: NO-GO.** Tasks 1–9 were not started. Nothing from this worktree is merged.

- Worktree: `/home/local/weigl/oc-trees/quickheap-spike`, branch `spike/static-core`
- Throwaway source: `src/edu/kit/quickheap/SpikeCore.java`, `src/edu/kit/quickheap/SpikeDiag.java`
- Load file: `project.key` — canonical `\settings` from `verify/project.key`, `\javaSource`
  pointed at the spike `src`, **no `\rules { ... }` block** (`\chooseContract` last)
- Tool: `verify/tools/key-cli/key-cli.jar`, bundled KeY 3.1.0-dev, JDK 21 (GraalVM CE 21.0.2)
- Budget: canonical `MaximumNumberOfAutomaticApplications = 150000`, per-contract
  `--timeout 120000` (`KEY_MAX_STEPS=150000` / `KEY_GUARD_S=120` equivalent)
- `sha256sum project.key` = `e727c5f68f7a0aa77cb247a88ad27aae2dd5488dee286239bbc1127c72a6f77d`

## The eight spike rows (literal results)

Command per row:

```bash
java -Xmx3g -jar verify/tools/key-cli/key-cli.jar prove \
  --choose-contract '<full contract name>' --timeout 120000 \
  --print-open-goals --proof final/<name>.proof --save-partial project.key
```

`--print-open-goals` prints at most the first 10 open goals for a large residual set; the
`OPEN-GOAL-COUNT`/`KEY_RESULT` count is the authoritative total. Logs are in `final/`.

| # | row | status | open goals | elapsed | literal open-goal shape |
|---|---|---|---:|---:|---|
| 1 | `SpikeCore::classify([I,int,int)` | open | 8 | 1.6 s | all 8 goals end in `pivots = null` |
| 2 | `SpikeCore::append([I,[I,[I,int,int,int)` | open | 223 | 78.2 s | printed sample 10/10 is `bsum{...}` content/multiset with `data = null` |
| 3 | `SpikeCore::partition([I,int,int,[I)` | open | 1228 | 113.8 s | printed sample 10/10 is `bsum{...}` split/multiset with `b = null` / `i_arr_2 = null` |
| 4 | `SpikeCore::writeOut([I,int)` | **closed** | 0 | 0.2 s | — |
| 5 | `SpikeCore::grown([I,int,int)` | **closed** | 0 | 1.7 s | — |
| 6 | `SpikeCore::wholeHeapSnapshot([I,[I,[I,int,int,[I)` | **timed_out** | 636 (at 120 s) | 120.0 s | printed sample 10/10 is nested `bsum{int b;}(0,nb,...) / bsum{int j;}(...)` with `data = null`, `lens = null`, `i_arr_2 = null` |
| 7 | `SpikeCore::randomIndex(long,int,[J)` | open | 2 | 0.5 s | both goals end in `stateOut = null` |
| 8 | `SpikeCore::upper31(long,[J)` (arithmetic-fact probe) | open | 2 | 0.4 s | both goals end in `stateOut = null` |

Exact null literals in the logs:

```
classify            8 ×  pivots = null
randomIndex         2 ×  stateOut = null
upper31             2 ×  stateOut = null
append             10 ×  data = null      (printed sample; 223 total)
partition          10 ×  b = null, 10 × i_arr_2 = null   (printed sample; 1228 total)
wholeHeapSnapshot  10 ×  data = null, 10 × lens = null, 10 × i_arr_2 = null
                          (printed sample; 636 total at timeout)
```

There is no `self` in these static methods, so the literal `self.field = null` string cannot
appear; the same null-disjunction family appears against the **array parameters**
(`pivots`, `data`, `b`, `lens`, `stateOut`) despite explicit `requires <array> != null` and
`requires <array>.length >= ...` preconditions. It is not the `self.field` spelling, but it is
the same family the design says must be gone.

## Isolation probes (why the rows are open)

Extra diagnostics in `SpikeDiag.java` separate the encoding from the arithmetic:

| probe | status | shape |
|---|---|---|
| `advance(long,long[])` — write `state*MULT+ADD` into `stateOut[0]` | **closed** | — (the `long[]` output/state encoding itself closes) |
| `writeLongRet2(long[],long)` — write `so[0]` **and** bounded `\result` | **closed** | — |
| `writeOut(int[],int)` — `int[]` output encoding | **closed** | — |
| `grown(int[],int,int)` — fresh-array return | **closed** | — |
| `castOnly(long)` — `0 <= (int)(s >>> 33)` | open | 1 goal: cast-range arithmetic, not null |
| `drawIndex(long,int)` — `((int)(s >>> 33)) % len` in `[0,len)` | open | 2 goals: cast + `jmod` range |
| `modOnly(int,int)` / `pureMod(long,int)` — `r % len` in `[0,len)` | open | 2 goals: `jmod(x,len) >= len`, `jmod(x,len) <= -1` refutations |

Budget and settings probes on the arithmetic facts:

- `castOnly` / `modOnly` / `drawIndex` at **600000 steps / 240 s**: unchanged
  (`openGoals` 1 / 2 / 2, all ~0.2 s). They are not budget-limited; the automatic strategy
  cannot discharge these arithmetic refutations.
- `intRules:javaSemantics` (all other settings canonical): `randomIndex` 6 goals (all
  `stateOut = null`), `castOnly` 2, `drawIndex` 4, `modOnly` 2 — no improvement.
- `advance` with the same `long[]` encoding closes, so the `stateOut = null` goal in
  `randomIndex`/`upper31` is tied to the combined range+state postcondition, not to the state
  write itself. Splitting into an advance row and a draw row would leave the draw row open on
  the same cast/`jmod` facts.

## Acceptance against design §6.5

| go criterion | measured |
|---|---|
| no `self.field = null` disjunction | literal `self` is absent (static), but **array-parameter null disjunctions remain in every open row** (`pivots`, `data`, `b`, `lens`, `stateOut`) |
| `classify` closes | **no** — 8/8 goals are `pivots = null` |
| non-sum clauses of `append`/`partition` close | **no** — both leave array-content/multiset `bsum` goals and null goals |
| tiny **whole-heap** multiset/snapshot closes | **no** — timed out at 636 goals; printed goals are the nested `bsum` family |
| `int[] out` / `long[] stateOut` / fresh-array encodings close | `int[] out` and fresh-array return close; the state write closes as `advance`; the combined `randomIndex` does not |
| static `randomIndex` and its arithmetic close **without** custom `userTaclets1` | **no** — `randomIndex` leaves `stateOut = null`; `castOnly`/`modOnly`/`drawIndex` leave unclosed cast/`jmod` range facts even at 600 k / 240 s, and `intRules:javaSemantics` does not help |

The spike therefore fails the hard gate on four independent criteria: the null family persists
for parameter arrays, the whole-heap sum/snapshot does not close, the array-content/sum family
of `append`/`partition` is open, and the static draw arithmetic cannot be closed without the
custom trusted layer.

## What this means

Per the plan (`Task 0` Step 5 and design §6.5/§6.8):

> No-go if static parameter methods still produce the null disjunctions, if the tiny whole-heap
> sum cannot be closed, if the arithmetic facts cannot be closed without custom taclets, or if
> the encodings add unclosable obligations; stop and reassess B/C.

**Stop here.** Tasks 1–9 are not started. The next step is the design's escalation: reassess
approach B (auxiliary summary state) first, then C (scripts/lemmas), before any production
refactor.

Nothing in this worktree is committed or merged. `SpikeCore.java`, `SpikeDiag.java`,
`project.key`, the logs and this result are throwaway evidence.
