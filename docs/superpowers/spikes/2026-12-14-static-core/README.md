# Static-core verification spike — archived evidence (2026-12-14)

This directory archives the throwaway spike from **Task 0** of the static-core verification plan.
The spike was a **NO-GO**; see [`RESULT.md`](RESULT.md).

## Contents

- `RESULT.md` — the full result, per-row status, and literal open-goal evidence.
- `src/edu/kit/quickheap/SpikeCore.java`, `SpikeDiag.java` — the throwaway spike source.
- `project.key`, `project-600k.key`, `project-java.key` — canonical KeY load files. They use
  `\javaSource "src"` relative to this directory and contain **no** custom `\rules` layer.
- `final/summary.tsv`, `final/main.list` — the per-row summary and contract list.

## Not committed

The raw KeY proof and log artifacts are large (hundreds of MB) and are intentionally not committed.
They remain in the throwaway worktree `/home/local/weigl/oc-trees/quickheap-spike` (if still
present) and can be regenerated from the source and load files here with
`verify/tools/key-cli/key-cli.jar`.

Nothing here is part of the Gradle build or the honest verification gate. The gate status remains
**7/14**, as recorded in the top-level `README.md`.
