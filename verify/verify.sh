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
# Rows run in parallel, at most KEY_JOBS at a time (default: nproc; KEY_JOBS=1 = sequential).
# A row that ends open or timed out is retried up to KEY_RETRIES more times (default 2).
# Each KeY run gets a Java heap of KEY_XMX (default 3g) and the JVM options KEY_JAVA_OPTS
# (default: constant identity hash, which makes the proof search deterministic).
#
# Saved proofs land in verify/proofs/<theorem>.proof.gz (gzipped) for every row: a closed proof for a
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
GUARD_S="${KEY_GUARD_S:-300}"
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

JOBS="${KEY_JOBS:-$(nproc 2>/dev/null || echo 1)}"
RETRIES="${KEY_RETRIES:-2}"
XMX="${KEY_XMX:-3g}"
# KEY_XMX_MAX (optional) caps per-row XMX= overrides, e.g. on CI runners with 16 GB of RAM.
# KeY's automatic proof search depends on iteration order over identity-hashed collections,
# so with the JVM's default (per-run random) identity hashes the same row can close in one run
# and stay open in the next. A constant identity hash makes the search order, and therefore the
# outcome, the same in every run; it costs speed (identity-hashed maps degrade to collision
# lists). Set KEY_JAVA_OPTS= (empty) to run with the JVM default.
# -XX:-UsePerfData: the JVM's performance counters are memory-mapped from
# /tmp/hsperfdata_<user>; a /tmp cleanup that empties it crashes every running KeY JVM with
# SIGBUS (seen 2026-12-19). KeY does not need the counters.
if [ "${KEY_JAVA_OPTS+set}" = set ]; then
  JAVA_OPTS="$KEY_JAVA_OPTS"
else
  JAVA_OPTS="-XX:+UnlockExperimentalVMOptions -XX:hashCode=2 -XX:-UsePerfData"
fi

# Heap size such as 6g or 512m in MB (for the KEY_XMX_MAX cap).
to_mb() { case "$1" in *g) echo $(( ${1%g} * 1024 ));; *m) echo "${1%m}";; *) echo "$1";; esac; }

# Prove one row; writes "<theorem>\t<status>\t<secs>\t<name>" to $PROOF_DIR/.row-<theorem>.tsv
# and a human-readable report to $PROOF_DIR/.row-<theorem>.txt (printed in list order later).
prove_row() {
  local name="$1" theorem="$2" overrides="${3:-}"
  local RUNLOG PROOF OUTPUT RC PARSED STATUS SECS REPORT ROW_KEY kv k v ROW_XMX="$XMX"
  RUNLOG="$(mktemp)"
  # Per-row strategy overrides (column 3: KEY=VALUE[,KEY=VALUE...]). Only proof-search
  # strategy options (*_OPTIONS_KEY*) may be overridden; they steer the automatic search and
  # cannot change the logic. Taclet options ("Choice") are fixed for every row.
  ROW_KEY="$RUN_KEY"
  if [ -n "$overrides" ]; then
    ROW_KEY="$(mktemp --suffix=.key)"
    cp "$RUN_KEY" "$ROW_KEY"
    IFS=',' read -ra kvs <<< "$overrides"
    for kv in "${kvs[@]}"; do
      k="${kv%%=*}"; v="${kv#*=}"
      # MAX_STEPS=<n> raises this row's step budget (a search limit, not a logic change).
      if [[ "$k" == MAX_STEPS && "$v" =~ ^[0-9]+$ ]]; then
        sed -i "s/\"MaximumNumberOfAutomaticApplications\" : [0-9]*/\"MaximumNumberOfAutomaticApplications\" : $v/" "$ROW_KEY"
        continue
      fi
      # XMX=<size> raises this row's JVM heap (e.g. XMX=16g); KEY_XMX_MAX caps it (CI runners).
      if [[ "$k" == XMX && "$v" =~ ^[0-9]+[gm]$ ]]; then
        ROW_XMX="$v"
        if [ -n "${KEY_XMX_MAX:-}" ] && [ "$(to_mb "$ROW_XMX")" -gt "$(to_mb "$KEY_XMX_MAX")" ]; then
          ROW_XMX="$KEY_XMX_MAX"
        fi
        continue
      fi
      if ! [[ "$k" =~ ^[A-Z0-9_]*OPTIONS_KEY[0-9]*$ && "$v" =~ ^[A-Z0-9_]+$ ]] \
         || ! grep -q "\"$k\" : " "$ROW_KEY"; then
        echo "== proving $theorem ==" > "$PROOF_DIR/.row-$theorem.txt"
        echo "   ERROR (bad override '$kv')" >> "$PROOF_DIR/.row-$theorem.txt"
        printf '%s\terror\t0\t%s\n' "$theorem" "$name" > "$PROOF_DIR/.row-$theorem.tsv"
        rm -f "$ROW_KEY" "$RUNLOG"; return
      fi
      sed -i "s/\"$k\" : \"[A-Z0-9_]*\"/\"$k\" : \"$v\"/" "$ROW_KEY"
    done
  fi
  PROOF="$PROOF_DIR/$theorem.proof"
  REPORT="$PROOF_DIR/.row-$theorem.txt"
  rm -f "$PROOF" "$PROOF.gz"
  # KeY's proof search is not deterministic from run to run (the same contract and
  # settings can close in one JVM and stop with open goals in the next), so a row that
  # ends open or timed out is retried up to KEY_RETRIES more times. Only a run that
  # closes the proof counts as closed; retrying never weakens what is proved.
  # Split KEY_JAVA_OPTS at spaces (the caller's IFS may be a tab).
  IFS=' ' read -r -a JOPTS <<< "$JAVA_OPTS"
  attempt=0
  while :; do
    attempt=$((attempt + 1))
    # KeY leaves large java_translations*.txt dumps in java.io.tmpdir; give each run its
    # own directory and remove it afterwards so a gate run does not fill /tmp.
    ROW_TMP="$(mktemp -d)"
    rm -f "$PROOF"
    set +e
    OUTPUT="$(timeout "$((GUARD_S + 90))" java -Xmx"$ROW_XMX" "${JOPTS[@]}" -Djava.io.tmpdir="$ROW_TMP" -jar "$CLI_JAR" prove \
        --choose-contract "$name" \
        --timeout "$TIMEOUT_MS" \
        --proof "$PROOF" \
        --save-partial \
        "$ROW_KEY" 2>&1)"
    RC="$?"
    set -e
    rm -rf "${ROW_TMP:?}"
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
      open|timed_out) [ "$attempt" -le "$RETRIES" ] || break ;;
      *) break ;;
    esac
  done
  {
    echo "== proving $theorem =="
    case "$STATUS" in
      closed) echo "   OK   ${SECS}s$([ "$attempt" -gt 1 ] && echo " (attempt $attempt)")" ;;
      open|timed_out) echo "   OPEN ($STATUS, ${SECS}s, exit $RC, $attempt attempts)" ;;
      *)
        echo "   ERROR (${SECS}s, exit $RC)"
        echo "   -- tail of log --"
        printf '%s\n' "$OUTPUT" | grep -aE 'KEY_ERROR|Error|Exception|errorMessage' | tail -4 | sed 's/^/   /'
        ;;
    esac
  } > "$REPORT"
  case "$STATUS" in
    closed) ;;
    open|timed_out) STATUS="open" ;;
    *) STATUS="error" ;;
  esac
  printf '%s\t%s\t%s\t%s\n' "$theorem" "$STATUS" "$SECS" "$name" > "$PROOF_DIR/.row-$theorem.tsv"
  # Store the saved proof gzipped (proofs reach tens of MB; KeY loads .proof.gz directly).
  [ -f "$PROOF" ] && gzip -f "$PROOF"
  rm -f "$RUNLOG"
  [ "$ROW_KEY" != "$RUN_KEY" ] && rm -f "$ROW_KEY"
  return 0
}

# Launch rows, at most $JOBS at a time (KEY_JOBS=1 gives the old sequential behaviour).
rows=()
IFS=$'\t'
while read -r name theorem overrides; do
  case "$name" in ''|\#*) continue;; esac
  rows+=("$theorem")
  rm -f "$PROOF_DIR/.row-$theorem.tsv" "$PROOF_DIR/.row-$theorem.txt"
  while [ "$(jobs -rp | wc -l)" -ge "$JOBS" ]; do wait -n || true; done
  prove_row "$name" "$theorem" "${overrides:-}" </dev/null &
done < "$LIST"
unset IFS
wait

for theorem in "${rows[@]}"; do
  cat "$PROOF_DIR/.row-$theorem.txt" 2>/dev/null || echo "== proving $theorem ==
   ERROR (no result)"
  if [ -f "$PROOF_DIR/.row-$theorem.tsv" ]; then
    cat "$PROOF_DIR/.row-$theorem.tsv" >> "$SUMMARY"
  else
    printf '%s\terror\t0\t?\n' "$theorem" >> "$SUMMARY"
  fi
  rm -f "$PROOF_DIR/.row-$theorem.tsv" "$PROOF_DIR/.row-$theorem.txt"
done
while IFS=$'\t' read -r t status _rest; do
  [ "$status" = closed ] && closed=$((closed + 1))
  [ "$status" != closed ] && fail=1
done < "$SUMMARY"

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
