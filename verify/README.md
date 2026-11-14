# verify/ — KeY verification pipeline (key-citool 1.7.0, bundles KeY 3.0.0-rc)

## Pinned tool (2026-11-14)

| Role | Artifact |
|---|---|
| Prover driver | `verify/tools/key-citool-1.7.0/key-citool-1.7.0-all.jar` |
| Release | https://github.com/wadoon/key-citool/releases/tag/v1.7.0 (asset `key-citool-1.7.0-all.jar`) |
| Bundled KeY | 3.0.0-rc (`de/uka/ilkd/key/util/version` inside the jar) |
| Requires | JDK 21; auto-mode default step budget raised via `--auto-mode-max-step` |

The earlier pin (`verify/tools/key-3.0.0/key-3.0.0-exe.jar`) is kept only for reference and
**must not be used for the CI gate**.

## Why the tool changed (soundness incident, 2026-11-12)

The raw KeY 3.0.0 `--auto` CLI **exits 0 and writes a `.proof` file even when a proof is not
closed** — e.g. `Number of goals remaining open: 1`/`Not proved` in the log with exit 0. The
project's first pipeline used `exit 0 && proof file exists` as its gate; every `.proof` committed
under it is a ~3.4 KB shell (settings + obligation header, **zero proof steps**). Consequently **all
theorems formerly marked "closed" (T1–T7 and the helper theorems) are actually unverified** and are
being re-proven under the honest gate.

`key-citool` decides closure via KeY's `Proof.closed()` API and returns a non-zero exit when any
selected contract stays open, so its result is trustworthy. It also selects contracts **by name**
(`--contract '<name>'`), eliminating the hash-order listing instability of `\chooseContract`.

## CLI reference (as used here)

```bash
CITOOL=verify/tools/key-citool-1.7.0/key-citool-1.7.0-all.jar
ENTRY=io.github.wadoon.keycitool.CheckerKt   # manifest Main-Class is broken; pass explicitly

# list contract names (dry run)
java -Xmx3g -cp "$CITOOL" "$ENTRY" --dry-run src/main/java

# prove one contract, fresh auto-mode (no proof replay)
java -Xmx3g -cp "$CITOOL" "$ENTRY" --color=NO --auto-mode-max-step 100000 \
      --contract 'edu.kit.quickheap.QuickHeap[edu.kit.quickheap.QuickHeap::size()].JML normal_behavior operation contract.0' \
      src/main/java
# exit 0 ⇔ "Proof closed." ⇔ closed; exit >0 ⇔ open (count of open proofs)

# useful flags: -v, -d, --statistics <json>, --xml-output <junit.xml>,
#   --z3 (run Z3 on open goals, if installed), --output-proof-path <dir> (save proofs),
#   --default-script <file>, --no-auto-mode (replay only), --read-contract-names-from-file
```

Verification is driven by `bash verify/verify.sh`, which reads
`verify/contracts.list` (tab-separated: ci-tool contract name → theorem id) and proves each
theorem fresh. Gate: exit 0 and per-theorem `Proof closed`.

## Theorem table (honest status, refreshed by `bash verify/verify.sh` on 2026-11-14)

| # | Theorem | Contract | Status |
|---|---------|----------|--------|
| T6 | `size()` | `QuickHeap::size` | ✅ closed |
| T6 | `isEmpty()` | `QuickHeap::isEmpty` | ✅ closed |
| T5 | ctor default | `QuickHeap::QuickHeap()` | ❌ open (auto-mode) |
| T5 | ctor seeded | `QuickHeap::QuickHeap(long)` | ❌ open (auto-mode) |
| T1 | `randomIndex(int)` | `QuickHeap::randomIndex(int)` | ❌ open (auto-mode) |
| T2 | `partition` | `QuickHeap::partition([I,int,int,[I)` | ❌ open (auto-mode) |
| T3 | `push(int)` | `QuickHeap::push(int)` | ❌ open (auto-mode) |
| H2 | `appendToBucket` | `QuickHeap::appendToBucket(int,int)` | ❌ open (auto-mode) |
| H1 | `classify(int)` | `QuickHeap::classify(int)` | ❌ open (auto-mode) |
| H3 | `growBucketArray(int)` | `QuickHeap::growBucketArray(int)` | ❌ open (auto-mode) |
| H3 | `growBucketCapacity()` | `QuickHeap::growBucketCapacity()` | ❌ open (auto-mode) |
| H3 | `growPivotCapacity()` | `QuickHeap::growPivotCapacity()` | ❌ open (auto-mode) |
| T4a | `pop()` (structure) | `QuickHeap::pop()` | ❌ open (auto-mode) |
| — | `drainBottom()` (helper) | `QuickHeap::drainBottom()` | ❌ open (auto-mode) |

"Open (auto-mode)" = the default automatic strategy (up to `--auto-mode-max-step`) does not close
the proof; these rows are the current work: tune strategy/SMT/scripts or strengthen invariants.
Re-run `bash verify/verify.sh` to refresh statuses.

## Soundness notes

- Closure is **always** `Proof.closed()` from within ci-tool; never `exit 0` of the raw jar and
  never "proof file exists".
- The gate re-proves from scratch per theorem (no replay of committed proofs), so a stale or
  hand-crafted `.proof` cannot pass. (`--no-auto-mode` exists for proof-profile CI if ever wanted.)
- KeY's embedded version is 3.0.0-rc. Deliberate deviations from the paper are listed in the
  design spec; proofs cover the deviations (e.g. empty-B′ branch ⇒ pivot removal).
