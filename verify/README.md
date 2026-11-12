# KeY verification setup

## Pinned version

- **KeY 3.0.0** (released 2026-07-23, Java 21, GPLv2+), GitHub release:
  `https://github.com/KeYProject/key/releases/tag/KeY-3.0.0`
- Asset: `key-3.0.0-exe.jar` (~57 MB)
- Runtime: JDK 21 (matches this repo's Gradle toolchain).
- Location: `verify/tools/key-3.0.0/key-3.0.0-exe.jar` (git-ignored; re-download
  with the command below if missing).

```sh
mkdir -p verify/tools/key-3.0.0
curl -L -o verify/tools/key-3.0.0/key-3.0.0-exe.jar \
  https://github.com/KeYProject/key/releases/download/KeY-3.0.0/key-3.0.0-exe.jar
```

Proofs are sensitive to the exact KeY version; do **not** upgrade the pinned
release without re-proving everything and updating this file.

## Command-line reference (KeY 3.0.0)

```
Usage: <main class> [--auto] [--auto-loadonly] [--clear-prefs] [--debug]
                    [--experimental] [--K-help] [--keep-fileRepos] [--last]
                    [--no-jmlspecs] [--no-pruning-closed] [--save-all]
                    [--show-properties] [--autosave=number] [--examples=FOLDER]
                    [--macro=STRING] [--tacletDir=FOLDER] [--timeout=INT]
                    [-v [=<verbosity>...]] [<inputFiles>...]
  --auto                start automatic prove procedure after initialisation without GUI
  --auto-loadonly       load files automatically without proving (for testing)
  --autosave=number     save intermediate proof states each n proof steps
  --timeout=INT         timeout for each automatic proof in ms (default: -1 = none)
  --no-jmlspecs         disable parsing JML specifications
  --save-all            save all selected contracts for automatic execution
  -v, --verbose[=<verbosity>...]
```

## How proofs are produced (headlessly)

KeY 3.0 has no CLI flag to pick a contract and no batch mode cleanly usable
non-interactively, so `verify.sh` drives its console contract selector:

1. `verify/quickheap.key` loads `../src/main/java` and instructs KeY to offer the
   contract chooser (`\chooseContract`). KeY then prints "Available Contracts"
   (one per JML operation contract in `QuickHeap.java`) and blocks on stdin for
   an index — we pipe the contract number for the theorem to prove.
2. The automatic strategy runs (per-proof `--timeout`, shell guard via `timeout(1)`).
3. On success KeY writes `verify/quickheap.auto.proof` (and `.auto.0.proof`,
   identical). `verify.sh` moves `.auto.0.proof` to `verify/proofs/<theorem>.proof`
   and records the result.

Contract indices are not stable across KeY invocations: the "Available
Contracts" ordering reshuffles between JVM runs (hash-based, independent of the
settings profile), so `verify.sh` uses the index in `contracts.list` only as a
starting hint and self-corrects by re-running with the index of the desired
method occurrence from the listing the current run prints.

The canonical strategy profile lives in `verify/settings/proof-settings.json`
and is installed to `~/.key/v3.0/proof-settings.json` **before every proof**:
KeY rewrites that user file to its own defaults after every invocation, and
strategy behaviour depends on a byte-identical profile at startup.

**Closure criterion (hardened).** KeY exits 0 and writes a `.proof` even when a
proof is *not* closed ("Not proved" in the log), so `verify.sh` records a
theorem as `closed` only if the proof file exists **and** the log contains no
"Not proved".

Run everything:

```sh
make -C verify check        # or: bash verify/verify.sh
```

Compare what is verified (theorem table) in `README.md`.

## Theorem table

| # | Theorem | Status |
|---|---------|--------|
| T5 | ctor default: establishes invariant, `nb==1,np==0,size_==0` | open (1 WD goal under hardened gate) |
| T5 | ctor seeded: same, with user seed | open (1 WD goal under hardened gate) |
| T6 | `size()`: `\result == size_` | closed (`verify/proofs/size.proof`) |
| T6 | `isEmpty()`: `\result == (size_ == 0)` | closed (`verify/proofs/isEmpty.proof`) |
| T1 | `randomIndex(len)`: `0 <= \result < len`, as `1 <= len` | open (under hardened gate) |
| T2 | `partition`: kept/moved bounds, multiset preservation, pivot retained | open (under hardened gate) |
| T3 | `push`: size exact, multiset shift, invariant preserved | open (under hardened gate) |
| H1 | `classify(x)`: first bucket with `pivots[b] <= x` else `np` | open (1 WD goal under hardened gate) |
| H2 | `appendToBucket(b,x)`: appends, size++ , multiset shift | open (under hardened gate) |
| H3 | `growBucketArray` / `growBucketCapacity` / `growPivotCapacity` | open (under hardened gate) |
| T4 | `pop` structural half (T4a): termination, size exact, invariant | **blocked** — KeY 3.0.0 auto-strategy cannot close the drain-loop obligations (see task-8 report) |

> **Caution (Nov 2026).** The `closed` status above refers to what KeY 3.0.0's
> automatic strategy proves headlessly under the canonical settings profile in
> `verify/settings/proof-settings.json`. KeY 3.0.0 exits 0 and writes a `.proof`
> even when a proof ends with "Not proved" (and saves proofs without an
> embedded proof tree, replay = re-proof), so the previous gate — which treated
> "a proof file exists" as closed — could not tell closure from failure.
> `verify.sh` now hardens this: a theorem is recorded `closed` only when the
> proof file exists **and** the log shows no "Not proved". Under that honest
> gate only `size` and `isEmpty` currently close; every other theorem of Tasks
> 1–7 has open goals, and T4a is blocked. Stale `.proof` shells of the
> previously "closed" theorems have been removed. See
> `.superpowers/sdd/2026-11-11-quickheap/task-8-report.md` for the evidence.

## Soundness notes

- **Integer semantics.** The default KeY choice is
  `intRules:arithmeticSemanticsIgnoringOF` (ints/longs treated as unbounded
  integers, *not* Java's overflow semantics). The `.key` load file does **not**
  accept an inline `\settings` block and the CLI exposes no choice flag, so the
  headless pipeline currently proves under the default. The verified program is
  written so that all arithmetic that matters is bounded by array lengths and
  cannot overflow in reachable states; this caveat is tracked as a follow-up in
  the ledger. (Replay of a `.proof` file does use that file's embedded settings.)
- **Termination.** `normal_behavior` contracts include termination (diamond
  modality); the pop loop is total because the empty-`B′` branch returns
  immediately (see the design doc, §6).
- **Nondeterminism.** The only nondeterministic point is `randomIndex` (seeded
  xorshift). Its contract guarantees only `0 <= \result < len`; all proofs are
  carried out for an *arbitrary* pivot index satisfying it, so randomness never
  weakens correctness.

## Tooling choices and dead ends (recorded for future editors)

- `ci-tool` 1.4.0 mini: incompatible with KeY 3.0 (its manifest references
  `de.uka.ilkd.key.CheckerKt` but ships the class as
  `io.github.wadoon.keycitool.CheckerKt`; at runtime it crashes against the
  3.0.0 classes — `KeYResourceManager` API drift). Not used; fresh re-proving
  is a stronger CI gate anyway.
- `\settings { ... }` inside the load file: rejected by the KeY 3.0 file-key
  parser (`InputMismatchException`); only `\chooseContract`, `\problem`,
  `\proofObligation`, `\proof` may follow `\javaSource`.
- Proof replay (`\proof "…";` in the load file): loads, but the automatic
  procedure effectively re-proves; that is what `verify.sh` does explicitly.
- SMT solvers (Z3/cvc5): optional speed-ups; none installed; the pure KeY
  strategy closes all proofs in this repo without them.
