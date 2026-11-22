#!/usr/bin/env bash
# Freshly proves every QuickHeap theorem with key-cli — the requirements-conformant headless
# KeY CLI (docs/keY-interface-requirements.md), bundling KeY 3.1.0-dev.
#
# The honest gate is key-cli's Proof.closed(): KEY_RESULT status "closed" (process exit 0)
# means the proof is closed; "open"/"timed_out"/"error" means it is not. The raw `--auto`
# CLI exits 0 even when a proof is not closed, so key-cli's explicit status is what makes
# this gate trustworthy (same rationale as the previous key-citool driver).
#
# Settings ride in verify/project.key (\settings). The step budget (MaximumNumberOfAutomatic
# Applications, §5.2 vocabulary has no step key) is taken from KEY_MAX_STEPS via a patched
# copy of project.key — the canonical file is never modified at runtime. Per-contract
# proof-search timeout is KEY_GUARD_S seconds (timed_out => exit 2, reported as open).
#
# Saved proofs land in verify/proofs/<theorem>.proof for every row: a closed proof for a
# closed contract, and a partial proof (header '// KEY_PROOF_STATUS open <n>') otherwise.
# They are git-ignored; re-check a stored proof with `key-cli replay`.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CLI_JAR="${KEY_CLI_JAR:-$ROOT/verify/tools/key-cli/key-cli.jar}"
SRC_DIR="$ROOT/src/main/java"
KEY_FILE="$ROOT/verify/project.key"
LIST="${KEY_LIST:-$ROOT/verify/contracts.list}"
PROOF_DIR="$ROOT/verify/proofs"
MAX_STEPS="${KEY_MAX_STEPS:-150000}"
GUARD_S="${KEY_GUARD_S:-120}"
TIMEOUT_MS=$((GUARD_S * 1000))

cd "$ROOT"

if [ ! -f "$CLI_JAR" ]; then
  echo "key-cli.jar missing at $CLI_JAR."
  echo "It is the requirements-conformant KeY CLI (docs/keY-interface-requirements.md);"
  echo "the local build is committed at verify/tools/key-cli/ (bundles KeY 3.1.0-dev)."
  exit 2
fi
if [ ! -f "$LIST" ]; then
  echo "Missing $LIST (column 1: contract name; column 2: theorem id)."
  exit 2
fi

# Prove against a patched copy of project.key: absolute \javaSource (the copy lives outside
# the repo) and the step budget from KEY_MAX_STEPS. Without project.key we fall back to the
# source folder and KeY defaults.
if [ -f "$KEY_FILE" ]; then
  RUN_KEY="$(mktemp --suffix=.key)"
  sed -e "s/\"MaximumNumberOfAutomaticApplications\" : [0-9]*/\"MaximumNumberOfAutomaticApplications\" : $MAX_STEPS/" \
      -e "s|\\\\javaSource \".*\"|\\\\javaSource \"$SRC_DIR\"|" "$KEY_FILE" > "$RUN_KEY"
  trap 'rm -f "$RUN_KEY"' EXIT
else
  RUN_KEY="$SRC_DIR"
fi

mkdir -p "$PROOF_DIR"
SUMMARY="$PROOF_DIR/.verify-summary.tsv"
: > "$SUMMARY"
fail=0
closed=0

# staus + seconds for the last KEY_RESULT record in a log file
parse_key_result() {
  python3 - "$1" <<'PY'
import json, sys
for line in open(sys.argv[1], errors="ignore"):
    line = line.strip()
    if line.startswith("KEY_RESULT"):
        try:
            r = json.loads(line[len("KEY_RESULT"):])
            print(f"{r.get('status','?')}\t{int(r.get('elapsedMs', 0) or 0)//1000}")
        except Exception:
            print("?")
PY
}

IFS=$'\t'
while read -r name theorem; do
  case "$name" in ''|\#*) continue;; esac
  echo "== proving $theorem =="
  RUNLOG="$(mktemp)"
  PROOF="$PROOF_DIR/$theorem.proof"
  rm -f "$PROOF"
  set +e
  OUTPUT="$(timeout "$((GUARD_S + 90))" java -Xmx3g -jar "$CLI_JAR" prove \
      --choose-contract "$name" \
      --timeout "$TIMEOUT_MS" \
      --proof "$PROOF" \
      --save-partial \
      "$RUN_KEY" 2>&1)"
  RC="$?"
  set -e
  printf '%s\n' "$OUTPUT" > "$RUNLOG"
  PARSED="$(parse_key_result "$RUNLOG")"
  STATUS="${PARSED%%$'\t'*}"
  SECS="${PARSED#*$'\t'}"
  if [ -z "$PARSED" ] && [ "$RC" -eq 124 ]; then
    STATUS="timed_out"; SECS="0"
  fi
  if [ -z "$PARSED" ]; then
    STATUS="error"; SECS="0"
  fi
  case "$STATUS" in
    closed)
      printf '%s\tclosed\t%s\t%s\n' "$theorem" "$SECS" "$name" >> "$SUMMARY"
      echo "   OK   ${SECS}s"
      closed=$((closed + 1))
      ;;
    open|timed_out)
      printf '%s\topen\t%s\t%s\n' "$theorem" "$SECS" "$name" >> "$SUMMARY"
      echo "   OPEN ($STATUS, ${SECS}s, exit $RC)"
      fail=1
      ;;
    *)
      printf '%s\terror\t%s\t%s\n' "$theorem" "$SECS" "$name" >> "$SUMMARY"
      echo "   ERROR (${SECS}s, exit $RC)"
      echo "   -- tail of log --"
      printf '%s\n' "$OUTPUT" | grep -aE 'KEY_ERROR|Error|Exception|errorMessage' | tail -4 | sed 's/^/   /'
      fail=1
      ;;
  esac
  rm -f "$RUNLOG"
done < "$LIST"

total=0; n_open=0; n_error=0
IFS=$'\t'
while read -r t status secs name; do
  case "$t" in ''|\#*) continue;; esac
  total=$((total + 1))
  case "$status" in
    closed) ;;
    open) n_open=$((n_open + 1));;
    *) n_error=$((n_error + 1));;
  esac
done < "$SUMMARY"

echo
echo "VERIFICATION SUMMARY: $total contracts — $closed closed, $n_open open, $n_error error"
awk -F'\t' '{printf "  %-18s %-8s %ss   %s\n", $1, $2, $3, $4}' "$SUMMARY"
if [ "$fail" -ne 0 ]; then
  echo "VERIFICATION FAILED — open theorems:"
  awk -F'\t' '$2 != "closed" {print "  " $1 "  (" $2 ")"}' "$SUMMARY"
  exit 1
fi
echo "ALL PROOFS CLOSED"
