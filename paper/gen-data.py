#!/usr/bin/env python3
"""Regenerate the paper's data files from the last proof-gate run.

Reads (all produced by verify/verify.sh):
  verify/contracts.list              row id, canonical contract name, per-row settings
  verify/proofs/.verify-summary.tsv  status and wall-clock seconds per row
  verify/proofs/<row>.proof.gz       saved proofs, gzipped (statistics are counted in them)

Writes:
  paper/generated/rows.csv           one line per row (input of the pgfplots figure)
  paper/generated/appendix-table.tex longtable body for Appendix A
  paper/generated/stats.tex          macros with aggregate numbers used in the text

The proof statistics are counted exactly as verify/overview.py counts them; the helper
functions are taken from that script so the two cannot drift apart.

Usage: python3 paper/gen-data.py
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OVERVIEW = os.path.join(ROOT, "verify", "overview.py")
PROOFS = os.path.join(ROOT, "verify", "proofs")
OUT = os.path.join(HERE, "generated")

# Reuse describe/settings/proof_stats from verify/overview.py (only its function part).
_src = open(OVERVIEW).read().split("\nrows = []")[0]
_ns = {"__file__": OVERVIEW}
_argv, sys.argv = sys.argv, [OVERVIEW, os.devnull]
exec(compile(_src, OVERVIEW, "exec"), _ns)
sys.argv = _argv
describe, settings, proof_stats = _ns["describe"], _ns["settings"], _ns["proof_stats"]

summary = {}
for line in open(os.path.join(PROOFS, ".verify-summary.tsv")):
    f = line.rstrip("\n").split("\t")
    if len(f) >= 3:
        summary[f[0]] = (f[1], int(f[2]) if f[2].isdigit() else 0)

rows = []
for line in open(os.path.join(ROOT, "verify", "contracts.list")):
    if not line.strip() or line.startswith("#"):
        continue
    p = line.rstrip("\n").split("\t")
    contract, name, ovr = p[0], p[1], (p[2] if len(p) > 2 else "")
    cls, sig, kind = describe(contract)
    status, secs = summary.get(name, ("not run", 0))
    st = proof_stats(os.path.join(PROOFS, name + ".proof")) if status == "closed" else None
    rows.append(dict(name=name, cls=cls, sig=sig, kind=kind, ovr=settings(ovr),
                     status=status, secs=secs, st=st))


def tex(s):
    return (s.replace("\\", "\\textbackslash{}").replace("_", "\\_").replace("&", "\\&")
             .replace("%", "\\%").replace("#", "\\#").replace("{", "\\{").replace("}", "\\}")
             .replace("\\textbackslash\\{\\}", "\\textbackslash{}"))


def short_sig(sig):
    """The parameter list of a contract's method; the row id already names the method."""
    if sig == "\\inv":
        return "\\textbackslash inv"
    m = re.match(r"(.*?)\((.*)\)$", sig)
    if not m:
        return tex(sig)
    args = m.group(2)
    return "(" + ("\\ldots" if len(args) > 14 else tex(args)) + ")"


def short_settings(ovr):
    # "2M steps" -> "2M", "16g heap" -> "16g": the appendix legend explains both.
    return tex(ovr.replace(" steps", "").replace(" heap", "").replace(", ", ","))


KIND = {"normal": "N", "exceptional": "E", "model definition": "M", "dependency": "D"}

os.makedirs(OUT, exist_ok=True)
with open(os.path.join(OUT, "rows.csv"), "w") as f:
    f.write("row,cls,secs,nodes,branches,contracts,loops\n")
    for r in rows:
        st = r["st"] or {}
        f.write(f"{r['name']},{r['cls']},{max(r['secs'], 1)},{max(st.get('nodes', 0), 1)},"
                f"{st.get('branches', 0)},{st.get('contracts', 0)},{st.get('loops', 0)}\n")

L = []
for cls in ("ClassicQuickHeap", "QuickHeap"):
    items = [r for r in rows if r["cls"] == cls]
    closed = sum(1 for r in items if r["status"] == "closed")
    L.append("\\midrule")
    L.append(f"\\multicolumn{{9}}{{l}}{{\\textbf{{\\texttt{{{cls}}}}}: {closed} of {len(items)} rows closed}}\\\\")
    L.append("\\midrule")
    for r in items:
        st = r["st"]
        mark = "" if r["status"] == "closed" else " (" + r["status"] + ")"
        if st:
            nums = f"{st['nodes']:,} & {st['branches']:,} & {st['contracts']} & {st['loops']}"
        else:
            nums = "-- & -- & -- & --"
        L.append(f"\\texttt{{{tex(r['name'])}}}{mark} & \\texttt{{{short_sig(r['sig'])}}} & "
                 f"{KIND.get(r['kind'], tex(r['kind']))} & {r['secs']:,} & {nums} & {short_settings(r['ovr'])}\\\\")
open(os.path.join(OUT, "appendix-table.tex"), "w").write("\n".join(L) + "\n")

M = []


def macro(name, value):
    M.append(f"\\newcommand{{\\{name}}}{{{value}}}")


letters = {"ClassicQuickHeap": "Classic", "QuickHeap": "Simd"}
for cls, tag in letters.items():
    items = [r for r in rows if r["cls"] == cls]
    sts = [r["st"] for r in items if r["st"]]
    secs = sum(r["secs"] for r in items)
    macro(f"stat{tag}Rows", len(items))
    macro(f"stat{tag}Closed", sum(1 for r in items if r["status"] == "closed"))
    macro(f"stat{tag}Secs", f"{secs:,}")
    macro(f"stat{tag}Hours", f"{secs / 3600:.1f}")
    macro(f"stat{tag}Nodes", f"{sum(s['nodes'] for s in sts):,}")
    macro(f"stat{tag}Branches", f"{sum(s['branches'] for s in sts):,}")
    macro(f"stat{tag}Contracts", f"{sum(s['contracts'] for s in sts):,}")
    macro(f"stat{tag}MedianSecs", sorted(r["secs"] for r in items)[len(items) // 2])
    macro(f"stat{tag}Within", sum(1 for r in items if r["secs"] <= 10))
    macro(f"stat{tag}Above", sum(1 for r in items if r["secs"] > 60))
    macro(f"stat{tag}Default", sum(1 for r in items if r["ovr"] == "default"))
    top = max(items, key=lambda r: r["secs"])
    macro(f"stat{tag}LongestRow", f"\\texttt{{{tex(top['name'])}}}")
    macro(f"stat{tag}LongestSecs", f"{top['secs']:,}")
all_secs = sum(r["secs"] for r in rows)
macro("statAllRows", len(rows))
macro("statAllClosed", sum(1 for r in rows if r["status"] == "closed"))
macro("statAllHours", f"{all_secs / 3600:.1f}")
macro("statAllNodes", f"{sum(r['st']['nodes'] for r in rows if r['st']):,}")
open(os.path.join(OUT, "stats.tex"), "w").write(
    "% Generated by paper/gen-data.py from the last gate run; do not edit.\n" + "\n".join(M) + "\n")
print(f"wrote {OUT}: {len(rows)} rows")
