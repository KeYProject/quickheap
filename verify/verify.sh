#!/usr/bin/env bash
# Freshly proves every theorem in verify/contracts.list with KeY 3.0.0, headlessly.
# A theorem "closes" iff KeY's automatic strategy finishes and writes a proof file.
# Stronger than replay: each run re-proves from scratch, so a stale or hand-crafted
# .proof can never fake a green run.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
KEY_JAR="$ROOT/verify/tools/key-3.0.0/key-3.0.0-exe.jar"
KEYFILE="$ROOT/verify/quickheap.key"
LIST="$ROOT/verify/contracts.list"
PROOF_DIR="$ROOT/verify/proofs"
TIME_MS="${KEY_TIMEOUT_MS:-3600000}"
GUARD_S="${KEY_GUARD_S:-3600}"

cd "$ROOT"
./gradlew classes -q >/dev/null

if [ ! -f "$KEY_JAR" ]; then
  echo "KeY jar missing at $KEY_JAR — see verify/README.md for the download."
  exit 2
fi
if [ ! -f "$LIST" ]; then
  echo "Missing $LIST (columns: <contract-index> <theorem-name>)."
  exit 2
fi

mkdir -p "$PROOF_DIR"
SUMMARY="$PROOF_DIR/.verify-summary.tsv"
: > "$SUMMARY"
fail=0

# Cross-check contract indices against KeY's fresh listing. KeY's contract order is
# deterministic for a fixed source but reshuffles when JML changes (hash-based), so a
# silent wrong-contract proof would otherwise be possible. contracts.list records the
# expected method per index; every proof run validates its own listing before being
# trusted.
run_sel() { # "$1" = log file to extract the contract listing from
  sed 's/\x1b\[[0-9;]*m//g' "$1" | awk '
    /Contract [0-9]+:/ { idx = $NF; gsub(":", "", idx); pending = idx; if (idx > max) max = idx; next }
    /Method:/ && pending != "" { sub(/^.*Method: /, ""); map[pending] = $0; pending = ""; next }
    END { for (i = 0; i <= max; i++) print i, map[i] }
  '
}

while read -r idx name method; do
  case "$idx" in ''|\#*) continue;; esac
  echo "== proving [$idx] $name =="
  rm -f "$ROOT/verify/quickheap.auto.proof" "$ROOT/verify/quickheap.auto.0.proof"
  RUNLOG="$(mktemp)"
  if (echo "$idx" | timeout "$GUARD_S" java -Xmx2g -jar "$KEY_JAR" --auto --timeout="$TIME_MS" \
        "$KEYFILE" >"$RUNLOG" 2>&1) && [ -s "$ROOT/verify/quickheap.auto.0.proof" ]; then
    actual="$(run_sel "$RUNLOG" | awk -v i="$idx" '$1 == i { $1=""; sub(/^ /, ""); print }')"
    rm -f "$RUNLOG"
    if [ "$actual" != "$method" ]; then
      echo "   CONTRACT INDEX DRIFT: [$idx] expected method '$method', listing says '$actual'"
      fail=1
      continue
    fi
    mv -f "$ROOT/verify/quickheap.auto.0.proof" "$PROOF_DIR/$name.proof"
    printf '%s\tclosed\n' "$name" >> "$SUMMARY"
    echo "   OK  -> $PROOF_DIR/$name.proof"
  else
    rm -f "$RUNLOG"
    printf '%s\tOPEN\n' "$name" >> "$SUMMARY"
    echo "   FAILED/OPEN or NOT CLOSED"
    fail=1
  fi
done < "$LIST"

rm -f "$ROOT/verify/quickheap.auto.proof" "$ROOT/verify/quickheap.auto.0.proof"

if [ "$fail" -ne 0 ]; then
  echo "VERIFICATION FAILED — open theorems:"
  awk -F'\t' '$2 != "closed" {print "  " $1}' "$SUMMARY"
  exit 1
fi
echo "ALL PROOFS CLOSED"
