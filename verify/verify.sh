#!/usr/bin/env bash
# Freshly proves every theorem in verify/contracts.list with KeY 3.0.0, headlessly.
# A theorem "closes" iff KeY's automatic strategy finishes, the log shows no
# "Not proved", and a proof file is written. Stronger than replay: each run
# re-proves from scratch, so a stale or hand-crafted .proof can never fake a
# green run.
#
# Selection: KeY's console selector accepts only a numeric index, and the
# "Available Contracts" ordering reshuffles between JVM invocations (hash-based,
# not settings-determined), so verify.sh uses the index from contracts.list as a
# hint and SELF-CORRECTS: it parses the listing printed by the current run and
# re-runs with the index of the occurrence of the desired method if it differs.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
KEY_JAR="$ROOT/verify/tools/key-3.0.0/key-3.0.0-exe.jar"
KEYFILE="$ROOT/verify/quickheap.key"
LIST="$ROOT/verify/contracts.list"
PROOF_DIR="$ROOT/verify/proofs"
SETTINGS="$ROOT/verify/settings/proof-settings.json"
SETTINGS_DIR="${HOME}/.key/v3.0"
TIME_MS="${KEY_TIMEOUT_MS:-3600000}"
GUARD_S="${KEY_GUARD_S:-3600}"

cd "$ROOT"
./gradlew classes -q >/dev/null

if [ ! -f "$KEY_JAR" ]; then
  echo "KeY jar missing at $KEY_JAR — see verify/README.md for the download."
  exit 2
fi
if [ ! -f "$LIST" ]; then
  echo "Missing $LIST (columns: <contract-index-hint> <theorem-name> <expected-method> [occurrence])."
  exit 2
fi
if [ ! -f "$SETTINGS" ]; then
  echo "Missing canonical settings profile at $SETTINGS."
  echo "Copy the profile used when deriving verify/contracts.list into verify/settings/."
  exit 2
fi

mkdir -p "$PROOF_DIR"
SUMMARY="$PROOF_DIR/.verify-summary.tsv"
: > "$SUMMARY"
fail=0

# Extract "<index> <method>" rows from a KeY run log's "Available Contracts" listing.
run_sel() { # "$1" = log file
  sed 's/\x1b\[[0-9;]*m//g' "$1" | awk '
    /Contract [0-9]+:/ { idx = $NF; gsub(":", "", idx); pending = idx; if (idx > max) max = idx; next }
    /Method:/ && pending != "" { sub(/^.*Method: /, ""); map[pending] = $0; pending = ""; next }
    END { for (i = 0; i <= max; i++) print i, map[i] }
  '
}

# Run KeY once for contract $idx, leaving log at $2 and (on success) the proof file.
run_key() { # $1=index $2=log
  mkdir -p "$SETTINGS_DIR"
  cp -f "$SETTINGS" "$SETTINGS_DIR/proof-settings.json"
  echo "$1" | timeout "$GUARD_S" java -Xmx2g -jar "$KEY_JAR" --auto --timeout="$TIME_MS" \
    "$KEYFILE" >"$2" 2>&1
}

# Print the 0-based occurrence index list "index method" rows; filter helper.
grep_idx() { # $1=method $2=occurrence; reads listing on stdin
  awk -v m="$1" -v o="$2" '$2 == m { if (c++ == o) { print $1; found = 1; exit } } END { if (!found) exit 7 }'
}

while read -r idx name method occ; do
  case "$idx" in ''|\#*) continue;; esac
  : "${occ:=0}"
  echo "== proving [$idx] $name (occurrence $occ of $method) =="
  guess="$idx"
  ok=0
  listing_tmp="$(mktemp)"
  for attempt in 1 2 3 4; do
    rm -f "$ROOT/verify/quickheap.auto.proof" "$ROOT/verify/quickheap.auto.0.proof"
    RUNLOG="$(mktemp)"
    if run_key "$guess" "$RUNLOG" && [ -s "$ROOT/verify/quickheap.auto.0.proof" ]; then
      run_sel "$RUNLOG" > "$listing_tmp"
      if resolved="$(grep_idx "$method" "$occ" < "$listing_tmp")"; then
        if [ "$resolved" != "$guess" ]; then
          echo "   listing drifted: $method (occ $occ) is at $resolved, not $guess; retrying"
          guess="$resolved"
          rm -f "$RUNLOG"
          continue
        fi
      else
        echo "   WARNING [attempt $attempt]: '$method' (occ $occ) not in listing; using $guess"
      fi
      ok=1
      break
    fi
    rm -f "$RUNLOG"
  done

  if [ "$ok" -eq 0 ]; then
    echo "   FAILED/OPEN - no usable proof run after retries"
    rm -f "$listing_tmp" "$RUNLOG" 2>/dev/null || true
    printf '%s\tOPEN\n' "$name" >> "$SUMMARY"
    fail=1
    continue
  fi

  actual="$(awk -v i="$guess" '$1 == i { $1=""; sub(/^ /, ""); print }' "$listing_tmp")"
  if [ "$actual" != "$method" ]; then
    echo "   CONTRACT INDEX DRIFT - expected '$method' at $guess, listing says '$actual'; OPEN"
    rm -f "$listing_tmp" "$RUNLOG"
    printf '%s\tOPEN\n' "$name" >> "$SUMMARY"
    fail=1
    continue
  fi

  if grep -aq "Not proved" "$RUNLOG"; then
    echo "   FAILED/OPEN - proof file written but log says 'Not proved'"
    rm -f "$listing_tmp" "$RUNLOG"
    printf '%s\tOPEN\n' "$name" >> "$SUMMARY"
    fail=1
    continue
  fi

  mv -f "$ROOT/verify/quickheap.auto.0.proof" "$PROOF_DIR/$name.proof"
  rm -f "$listing_tmp" "$RUNLOG"
  printf '%s\tclosed\n' "$name" >> "$SUMMARY"
  echo "   OK  -> $PROOF_DIR/$name.proof"
done < "$LIST"

rm -f "$ROOT/verify/quickheap.auto.proof" "$ROOT/verify/quickheap.auto.0.proof"

if [ "$fail" -ne 0 ]; then
  echo "VERIFICATION FAILED - open theorems:"
  awk -F'\t' '$2 != "closed" {print "  " $1}' "$SUMMARY"
  exit 1
fi
echo "ALL PROOFS CLOSED"
