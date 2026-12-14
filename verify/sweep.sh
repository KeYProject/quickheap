#!/usr/bin/env bash
# LEGACY / HISTORICAL — not part of the verification gate.
#
# This script records the 2026-11-14 settings-profile sweep. It requires the
# retired key-citool 1.7.0 driver (KeY 3.0.0-rc):
#
#   verify/tools/key-citool-1.7.0/key-citool-1.7.0-all.jar
#   (github.com/wadoon/key-citool; NOT in this repository)
#
# The sweep's conclusion was baked into verify/project.key, and the current gate
# uses verify/tools/key-cli/key-cli.jar via `bash verify/verify.sh`. This file is
# retained only as a historical record; it exits immediately if the citool jar
# is absent (the normal case).
#
# Usage (only with the citool jar restored): bash verify/sweep.sh [contractFilter] [maxSteps]
set -u
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
CITOOL_JAR="$ROOT/verify/tools/key-citool-1.7.0/key-citool-1.7.0-all.jar"
if [ ! -f "$CITOOL_JAR" ]; then
  echo "legacy: $CITOOL_JAR is not present; this sweep is historical only." >&2
  echo "The current gate is: bash verify/verify.sh" >&2
  exit 2
fi
CP="$CITOOL_JAR:$ROOT/verify/goalviewer"
FILTER="${1:-growBucketArray}"
STEPS="${2:-100000}"
SRC="$ROOT/src/main/java"
LOG="$ROOT/verify/.sweep.csv"
: > "$LOG"

mkcfg() { # $1=outfile $2=body
  python3 - "$1" "$2" "$ROOT" <<'EOF'
import sys
body = sys.argv[2]
root = sys.argv[3]
s = ("\\settings { \"Choice\" : { " + body + " } }\n"
     "\\javaSource \"" + root + "/src/main/java\";\n"
     "\\chooseContract\n")
open(sys.argv[1], 'w').write(s)
EOF
}

run() { # $1=label $2=cfgfile
  local out
  out="$(timeout 1200 java -Xmx3g -cp "$CP" GoalViewer "$2" "$STEPS" "$FILTER" 2>/dev/null | sed 's/\x1b\[[0-9;]*m//g' | grep -aE '^   closed=|^SUMMARY|GOAL-CLASSES' | tr '\n' ';')"
  echo "$1 | $out" | tee -a "$LOG"
}

# Profile 0: in-code defaults (no settings at all) — baseline
B0="$LOG".dflt; rm -f "$B0"
echo "== 0) DEFAULT (in-code) =="
timeout 1200 java -Xmx3g -cp "$CP" GoalViewer "$SRC" "$STEPS" "$FILTER" 2>/dev/null | sed 's/\x1b\[[0-9;]*m//g' | grep -aE '^   closed=|^SUMMARY|GOAL-CLASSES' | sed 's/^/DEFAULT | /' | tee -a "$LOG"

# Profiles 1..n via key files (settings first, then \javaSource, then \chooseContract)
i=1
for body in \
  '"intRules":"intRules:javaSemantics"' \
  '"intRules":"intRules:javaSemantics","assertions":"assertions:off"' \
  '"intRules":"intRules:javaSemantics","reach":"reach:off"' \
  '"intRules":"intRules:javaSemantics","assertions":"assertions:off","reach":"reach:off"' \
  '"intRules":"intRules:javaSemantics","assertions":"assertions:off","reach":"reach:off","runtimeExceptions":"runtimeExceptions:ignore"' \
  '"intRules":"intRules:javaSemantics","assertions":"assertions:off","programRules":"programRules:Java"' \
; do
  f="/tmp/sweep-$i.key"
  mkcfg "$f" "$body"
  echo "== $i) $body =="
  run "$i) $body" "$f"
  i=$((i+1))
done

echo "DONE. summary in $LOG"
