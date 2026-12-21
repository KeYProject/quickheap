# Paper: verifying QuickHeaps in Java with JML and KeY

A LaTeX paper (LIPIcs format) about the case study in this repository.

| File | Content |
|------|---------|
| `quickheap-key.tex` | the paper |
| `preamble.tex` | packages, colours, TikZ styles, the JML listings style |
| `figures/*.tex` | TikZ/pgfplots figures, `\input` by the paper |
| `references.bib` | bibliography |
| `gen-data.py` | regenerates `generated/` from the last proof-gate run |
| `generated/` | `stats.tex` (numbers used in the text), `appendix-table.tex` (Appendix A), `rows.csv` (plot data) |
| `lipics-v2021.cls`, `lipics-logo-bw.pdf`, `cc-by.pdf`, `orcid.pdf`, `LIPICS-LICENSE.md` | LIPIcs class files (see below) |

## Build

```bash
cd paper
latexmk -pdf -outdir=build quickheap-key.tex
# or: pdflatex quickheap-key && bibtex quickheap-key && pdflatex quickheap-key && pdflatex quickheap-key
```

A full TeX Live (2023 or later) has every package the paper uses: tikz/pgf, pgfplots, listings,
booktabs, longtable, xspace, and the packages the LIPIcs class loads. Build outputs are
git-ignored.

## Updating the numbers

The statistics (runtimes, proof nodes, branches, contract applications, per-row settings) come
from the proof gate. After a gate run (`bash verify/verify.sh`), run

```bash
python3 paper/gen-data.py
```

It reads `verify/contracts.list`, `verify/proofs/.verify-summary.tsv` and the saved proofs in
`verify/proofs/`, counts the proof statistics exactly as `verify/overview.py` does (it reuses that
script's functions), and rewrites `generated/`. The committed `generated/` files come from the
gate summary of 2026-12-21 (all 232 rows closed, new `key-cli` build).

## Provenance of the LIPIcs class

`lipics-v2021.cls`, `lipics-logo-bw.pdf`, `cc-by.pdf`, `orcid.pdf` and the licence text
(`LIPICS-LICENSE.md`, LPPL 1.3c) were copied unmodified from the official Dagstuhl repository
<https://github.com/dagstuhl-publishing/styles>, folder `LIPIcs/authors/`, commit
`2c1cab75bbcdf0d7dc0aa2ac3fece512a50f9848` (2024-11-06). SHA-256:

```
ecae53dfd29c7b22d02a9065327c104760fb726a028b146d556732021a5977f0  lipics-v2021.cls
23cf408069b707ff63ca2a92565197c7aa9c93a029f210fc7197e01bb37de5e0  lipics-logo-bw.pdf
91ab98989270efcbd884dff88f0cb67e48e4a7b8368895d761a070b2c43cf58a  cc-by.pdf
503580772e93ea803050d3a9db56736517ba78592010f486ba007e03e5a439cf  orcid.pdf
```
