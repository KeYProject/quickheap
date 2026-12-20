# Static-core verification spike — archived evidence (2026-12-14)

This directory archives the throwaway spike from **Task 0** of the static-core verification plan.
The spike was a **NO-GO**; see [`RESULT.md`](RESULT.md).

## Contents

- `RESULT.md` — the full result, per-row status, and literal open-goal evidence.
- `src/edu/kit/quickheap/SpikeCore.java`, `SpikeDiag.java` — the throwaway spike source.
- `project.key`, `project-600k.key`, `project-java.key` — canonical KeY load files. They use
  `\javaSource "src"` relative to this directory and contain **no** custom `\rules` layer.
- `final/summary.tsv`, `final/main.list` — the per-row summary and contract list.

## Raw artifacts

The raw KeY proof/log artifacts are committed under [`artifacts/`](artifacts/) (about 365 MB in
the working tree; Git stores identical blobs once and compresses text in the pack):

- `artifacts/final/` — the final per-row `.proof.gz` (gzipped proofs) and `.log` files, `summary.tsv`, and `main.list`.
- `artifacts/logs/` — the probe and diagnostic logs/proofs, including the 600k-step runs.
- `artifacts/diag*.txt` — diagnostic output.

They can also be regenerated from the source and load files here with
`verify/tools/key-cli/key-cli.jar`.

Nothing here is part of the Gradle build or the honest verification gate. The gate status remains
**7/14**, as recorded in the top-level `README.md`.
