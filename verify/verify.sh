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

while read -r idx name; do
  case "$idx" in ''|\#*) continue;; esac
  echo "== proving [$idx] $name =="
  rm -f "$ROOT/verify/quickheap.auto.proof" "$ROOT/verify/quickheap.auto.0.proof"
  if (echo "$idx" | timeout "$GUARD_S" java -Xmx2g -jar "$KEY_JAR" --auto --timeout="$TIME_MS" \
        "$KEYFILE" >/dev/null 2>&1) && [ -s "$ROOT/verify/quickheap.auto.0.proof" ]; then
    mv -f "$ROOT/verify/quickheap.auto.0.proof" "$PROOF_DIR/$name.proof"
    printf '%s\tclosed\n' "$name" >> "$SUMMARY"
    echo "   OK  -> $PROOF_DIR/$name.proof"
  else
    printf '%s\tOPEN\n' "$name" >> "$SUMMARY"
    echo "   FAILED/OPEN"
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
