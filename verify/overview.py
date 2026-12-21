#!/usr/bin/env python3
"""Write a Markdown overview of every gate row: status, runtime and proof statistics.

Inputs (all produced by verify/verify.sh):
  * verify/contracts.list            row name, canonical contract name, per-row settings
  * verify/proofs/.verify-summary.tsv  status and wall-clock seconds of the last gate run
  * verify/proofs/<row>.proof.gz     saved proofs (closed rows; plain .proof also accepted)

Statistics are read from the saved proof file, so they describe the proof that closed:
  * nodes     -- proof-tree nodes, one per rule application ("One Step Simplification" counts
                 as one node although it bundles many rewrites)
  * branches  -- branch labels in the proof tree (0 for a proof without case splits)
  * contracts -- method-contract applications ("Use Operation Contract")
  * loops     -- loop-invariant applications
  * axioms    -- applications of model-method/class axioms (Contract_axiom_for_..., ...)
Runtime is the wall-clock time of the gate run (one JVM per row, constant identity hash);
it depends on the machine and on how many rows ran in parallel.

Usage: python3 verify/overview.py [OUTPUT.md]   (default: docs/verification/contract-overview.md)
"""
import gzip
import os
import re
import sys
from collections import OrderedDict
from datetime import date

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
LIST = os.path.join(ROOT, "verify", "contracts.list")
PROOFS = os.path.join(ROOT, "verify", "proofs")
SUMMARY = os.path.join(PROOFS, ".verify-summary.tsv")
OUT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "docs", "verification", "contract-overview.md")

ABBREV = OrderedDict([
    ("NON_LIN_ARITH_OPTIONS_KEY=NON_LIN_ARITH_NONE", "NL"),
    ("CLASS_AXIOM_OPTIONS_KEY=CLASS_AXIOM_DELAYED", "DEL"),
    ("CLASS_AXIOM_OPTIONS_KEY=CLASS_AXIOM_OFF", "OFF"),
    ("QUANTIFIERS_OPTIONS_KEY=QUANTIFIERS_NON_SPLITTING_WITH_PROGS", "WP"),
    ("QUANTIFIERS_OPTIONS_KEY=QUANTIFIERS_INSTANTIATE", "INST"),
])


def settings(overrides):
    out = []
    for kv in [x for x in overrides.split(",") if x]:
        if kv in ABBREV:
            out.append(ABBREV[kv])
        elif kv.startswith("MAX_STEPS="):
            n = int(kv.split("=")[1])
            out.append(f"{n // 1000000}M steps" if n % 1000000 == 0 else f"{n} steps")
        elif kv.startswith("XMX="):
            out.append(kv.split("=")[1] + " heap")
        else:
            out.append(kv)
    return ", ".join(out) or "default"


def describe(contract):
    """(class, method signature, kind) from a canonical contract name."""
    m = re.match(r"edu\.kit\.quickheap\.(\w+)\[[\w.]+::(.*?)\]\.JML (.*?)\.\d+$", contract)
    if not m:
        return "?", contract, ""
    cls, sig, kind = m.groups()
    sig = sig.replace("[I", "int[]")
    kind = (kind.replace(" operation contract", "")
                .replace("normal_behavior", "normal").replace("exceptional_behavior", "exceptional")
                .replace("model_behavior", "model definition").replace("accessible clause", "dependency"))
    if sig.startswith("$inv("):
        sig = "\\inv"
    return cls, sig, kind


def proof_stats(path):
    """Statistics of a saved proof; reads <path>.gz (as the gate stores it) or plain <path>."""
    if os.path.exists(path + ".gz"):
        with gzip.open(path + ".gz", "rb") as f:
            raw = f.read()
    elif os.path.exists(path):
        with open(path, "rb") as f:
            raw = f.read()
    else:
        return None
    text = raw.decode("utf-8", errors="ignore")
    size = len(raw)  # uncompressed size, the same whether or not the file is gzipped
    nodes = len(re.findall(r'\((?:rule|builtin) "', text))
    branches = len(re.findall(r'\(branch ', text))
    return {
        "nodes": nodes,
        "branches": branches,
        "contracts": text.count('(builtin "Use Operation Contract"'),
        "loops": len(re.findall(r'\(rule "loopScopeInv\w*"', text)) + text.count('(builtin "Loop Invariant"'),
        "deps": text.count('(builtin "Use Dependency Contract"'),
        "axioms": len(re.findall(r'\(rule "(?:Contract_axiom_for_|Class_invariant_axiom_for_|Partial_inv_axiom_for_|Definition_axiom_for_)', text)),
        "size": size,
    }


def human(n):
    for unit in ("B", "KB", "MB", "GB"):
        if n < 1024:
            return f"{n:.0f} {unit}" if unit == "B" else f"{n:.1f} {unit}"
        n /= 1024
    return f"{n:.1f} TB"


rows = []
for line in open(LIST):
    if not line.strip() or line.startswith("#"):
        continue
    parts = line.rstrip("\n").split("\t")
    contract, name = parts[0], parts[1]
    rows.append((name, contract, parts[2] if len(parts) > 2 else ""))

summary = {}
if os.path.exists(SUMMARY):
    for line in open(SUMMARY):
        f = line.rstrip("\n").split("\t")
        if len(f) >= 3:
            summary[f[0]] = (f[1], int(f[2]) if f[2].isdigit() else 0)

groups = OrderedDict()
for name, contract, ovr in rows:
    cls, sig, kind = describe(contract)
    status, secs = summary.get(name, ("not run", 0))
    st = proof_stats(os.path.join(PROOFS, name + ".proof")) if status == "closed" else None
    groups.setdefault(cls, []).append((name, sig, kind, ovr, status, secs, st))

L = []
L.append("# Contract overview: every gate row, its proof and its statistics")
L.append("")
L.append(f"Generated by `python3 verify/overview.py` on {date.today().isoformat()} from the last run of")
L.append("`verify/verify.sh` (status and runtime) and the proofs it saved in `verify/proofs/`.")
L.append("Regenerate it after a gate run; the proof files themselves are not committed.")
L.append("")
L.append("Columns:")
L.append("* **status**: result of the last gate run (closed = KeY's `Proof.closed()`).")
L.append("* **time**: wall-clock seconds of that run, with many rows in parallel and a constant identity")
L.append("  hash (`-XX:hashCode=2`); it varies with machine and load.")
L.append("* **nodes**: proof-tree nodes, one per rule application (a *One Step Simplification* node")
L.append("  bundles many rewrites and counts once). The step budget (`MAX_STEPS`) limits this number.")
L.append("* **branches**: branch labels in the proof tree (a closed proof with no split has 0).")
L.append("* **contracts / dependency uses / loops / axioms**: applications of method contracts, of")
L.append("  dependency (`accessible`) contracts, of loop invariants, and of")
L.append("  model-method/class axioms (`Contract_axiom_for_…`, invariant axioms).")
L.append("* **settings**: per-row strategy overrides on top of `verify/project.key`: NL =")
L.append("  `NON_LIN_ARITH_NONE`, DEL = `CLASS_AXIOM_DELAYED`, OFF = `CLASS_AXIOM_OFF`, WP =")
L.append("  `QUANTIFIERS_NON_SPLITTING_WITH_PROGS`, INST = `QUANTIFIERS_INSTANTIATE`; plus step budget")
L.append("  and JVM heap where raised.")
L.append("")

order = sorted(groups, key=lambda c: (c != "ClassicQuickHeap", c))
L.append("## Summary")
L.append("")
L.append("| class | rows | closed | sum of row times (s) | proof nodes | longest row |")
L.append("|---|---:|---:|---:|---:|---|")
for cls in order:
    items = groups[cls]
    longest = max(items, key=lambda i: i[5])
    L.append(f"| `{cls}` | {len(items)} | {sum(1 for i in items if i[4] == 'closed')} | "
             f"{sum(i[5] for i in items)} | {sum(i[6]['nodes'] for i in items if i[6]):,} | "
             f"`{longest[0]}` ({longest[5]} s) |")
L.append("")
for cls in order:
    items = groups[cls]
    closed = sum(1 for i in items if i[4] == "closed")
    tot_t = sum(i[5] for i in items)
    tot_n = sum(i[6]["nodes"] for i in items if i[6])
    L.append(f"## `{cls}`: {closed} of {len(items)} rows closed")
    L.append("")
    L.append(f"Sum of row runtimes: {tot_t} s ({tot_t / 3600:.1f} h of CPU-bound wall time); "
             f"sum of proof nodes: {tot_n:,}.")
    L.append("")
    top = sorted(items, key=lambda i: -i[5])[:10]
    L.append("Longest rows: " + ", ".join(f"`{i[0]}` {i[5]} s" for i in top) + ".")
    L.append("")
    L.append("| row | method | kind | status | time (s) | nodes | branches | contracts | dependency uses | loops | axioms | proof size | settings |")
    L.append("|---|---|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---|")
    for name, sig, kind, ovr, status, secs, st in items:
        mark = "✅ closed" if status == "closed" else ("❌ " + status)
        if st:
            cols = [f"{st['nodes']:,}", f"{st['branches']:,}", str(st["contracts"]), str(st["deps"]), str(st["loops"]),
                    str(st["axioms"]), human(st["size"])]
        else:
            cols = ["–"] * 7
        sig_md = sig.replace("|", "\\|")
        L.append(f"| `{name}` | `{sig_md}` | {kind} | {mark} | {secs} | " + " | ".join(cols) + f" | {settings(ovr)} |")
    L.append("")

os.makedirs(os.path.dirname(OUT) or ".", exist_ok=True)
open(OUT, "w").write("\n".join(L) + "\n")
print(f"wrote {OUT}: {sum(len(v) for v in groups.values())} rows")
