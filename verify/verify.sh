#!/usr/bin/env bash
# Freshly proves every theorem with key-citool 1.7.0 (-all bundle, contains KeY 3.0.0-rc).
#
# Why ci-tool instead of the raw `--auto` CLI: the raw jar exits 0 and writes a proof
# file EVEN WHEN a proof is not closed, so `exit 0 && file exists` was an unsound gate
# and committed "proofs" were shells. ci-tool decides closure via KeY's Proof.closed()
# API and exits non-zero for open proofs, so its result is trustworthy.
#
# Note: requires the explicit entry point
#   io.github.wadoon.keycitool.CheckerKt
# because the jar's manifest points at the nonexistent de.uka.ilkd.key.CheckerKt
# (known upstream defect).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CITOOL_JAR="$ROOT/verify/tools/key-citool-1.7.0/key-citool-1.7.0-all.jar"
ENTRY="io.github.wadoon.keycitool.CheckerKt"
SRC_DIR="$ROOT/src/main/java"
LIST="$ROOT/verify/contracts.list"
PROOF_DIR="$ROOT/verify/proofs"
MAX_STEPS="${KEY_MAX_STEPS:-100000}"   # strategy step budget per theorem
GUARD_S="${KEY_GUARD_S:-600}"          # wall clock guard per theorem (seconds)

cd "$ROOT"
./gradlew classes -q >/dev/null

if [ ! -f "$CITOOL_JAR" ]; then
  echo "ci-tool jar missing at $CITOOL_JAR."
  echo "Download the release `-all` asset: https://github.com/wadoon/key-citool/releases/tag/v1.7.0"
  exit 2
fi
if [ ! -f "$LIST" ]; then
  echo "Missing $LIST (column 1: ci-tool contract name; see verify/README.md)."
  exit 2
fi

mkdir -p "$PROOF_DIR"
SUMMARY="$PROOF_DIR/.verify-summary.tsv"
: > "$SUMMARY"
fail=0

# column 1 = ci-tool contract name; column 2 = theorem id (tab-separated)
IFS=$'\t'
while read -r name theorem; do
  case "$name" in ''|\#*) continue;; esac
  echo "== proving $theorem =="
  RUNLOG="$(mktemp)"
  set +e
  OUTPUT="$(timeout "$GUARD_S" java -Xmx3g -cp "$CITOOL_JAR" "$ENTRY" --color=NO \
      --auto-mode-max-step "$MAX_STEPS" \
      --contract "$name" "$SRC_DIR" 2>&1)"
  RC="$?"
  set -e
  printf '%s\n' "$OUTPUT" > "$RUNLOG"
  if [ "$RC" -eq 0 ] && printf '%s\n' "$OUTPUT" | grep -aq "Proof closed"; then
    printf '%s\tclosed\n' "$theorem" >> "$SUMMARY"
    echo "   OK   ($(printf '%s\n' "$OUTPUT" | grep -a 'Auto-mode took' | sed 's/.*//;s/^ *//' | tr '\n' ' ') )"
    rm -f "$RUNLOG"
  else
    printf '%s\tOPEN\n' "$theorem" >> "$SUMMARY"
    echo "   FAILED/OPEN (exit $RC)"
    echo "   -- tail of log --"
    printf '%s\n' "$OUTPUT" | grep -aE 'Contract:|Proof closed|Proof open|Exception|Error' | tail -5 | sed 's/^/   /'
    rm -f "$RUNLOG"
    fail=1
  fi
done < "$LIST"

if [ "$fail" -ne 0 ]; then
  echo "VERIFICATION FAILED — open theorems:"
  awk -F'\t' '$2 != "closed" {print "  " $1}' "$SUMMARY"
  exit 1
fi
echo "ALL PROOFS CLOSED"
