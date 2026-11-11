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

Contract indices are positional — update `verify/contracts.list` whenever the
annotated methods in `QuickHeap.java` change, and re-check the printed
"Available Contracts" listing the first time.

Run everything:

```sh
make -C verify check        # or: bash verify/verify.sh
```

Compare what is verified (theorem table) in `README.md`.

## Theorem table

| # | Theorem | Proof file | Status |
|---|---------|-----------|--------|
| T5 | ctor default: establishes invariant, `nb==1,np==0,size_==0` | `verify/proofs/ctor-default.proof` | closed |
| T5 | ctor seeded: same, with user seed | `verify/proofs/ctor-seeded.proof` | closed |
| T6 | `size()`: `\result == size_` | `verify/proofs/size.proof` | closed |
| T6 | `isEmpty()`: `\result == (size_ == 0)` | `verify/proofs/isEmpty.proof` | closed |
| T1 | `randomIndex(len)`: `0 <= \result < len`, as `1 <= len` | `verify/proofs/randomIndex.proof` | closed |
| T2 | `partition`: kept/moved bounds, multiset preservation, `m==0 ⇒ pivot is min`, pivot retained (`1 <= \result`) | `verify/proofs/partition.proof` | closed |
| T3 | `push`: size exact, multiset shift `+(v==x)`, invariant preserved | `verify/proofs/push.proof` | closed |
| H1 | `classify(x)`: returns first bucket with `pivots[b] <= x` else `np` (binary search contract) | `verify/proofs/classify.proof` | closed |
| H2 | `appendToBucket(b,x)`: appends, size++ , per-bucket multiset shift | `verify/proofs/appendToBucket.proof` | closed |
| H3 | `growBucketArray` / `growBucketCapacity` / `growPivotCapacity`: content-preserving growth | `verify/proofs/grow*.proof` | closed |
| T4 | `pop`: termination, size exact, result is global min, multiset shift `-(v==\result)` | `verify/proofs/pop.proof` | pending (tasks 8-9) |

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
