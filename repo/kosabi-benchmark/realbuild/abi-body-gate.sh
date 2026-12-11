#!/bin/bash
# abi-body-gate.sh <expected module count> (env ROOT, OUT, STDLIB_CHECK_CP, JAVA_HOME): run abi-body-check.sh on every
# module with a Kosabi ABI and fail unless every row has counts and the number of rows equals the expected count.
# Prints the per-module rows, then one summary line. Exit 0 only when every module checked and none differs.
set -u
want=${1:?expected module count}; ROOT=${ROOT:?}; OUT=${OUT:?}
mkdir -p "$OUT"  # the 2> redirect below needs it before abi-body-check.sh creates its subdirectories
here=$(cd "$(dirname "$0")" && pwd -P)
rows=$(cd "$ROOT" && find . -maxdepth 8 -path '*/build/kosabi/abi.jar' -not -path './repo/*' | sed 's#^\./##; s#/build/kosabi/abi.jar##' | sort |
  xargs -P "${ABI_BODY_PARALLEL:-8}" -n1 "$here/abi-body-check.sh" 2>"$OUT/stderr.txt" | grep -v '^Picked up' | sort)
echo "$rows"
n=$(echo "$rows" | grep -c .); failed=$(echo "$rows" | grep -c ' CHECK-FAILED ')
ok=$(echo "$rows" | awk '$2 ~ /^[0-9]+$/' | grep -c .)
# A module with differences passes only when every differing inline function is on the allowlist.
allow="$here/abi-body-allowlist.txt"; diff=0
for m in $(echo "$rows" | awk '$2 ~ /^[0-9]+$/ && $2 > 0 {print $1}'); do
  key=$(echo "$m" | tr / _)
  bad=$(sed -n '/^public inline functions with different bytecode/,/^API differences/p' "$OUT/out/$key.txt" | grep '^  ' | sed 's/^  //' |
    while read -r f; do grep -v '^#' "$allow" | awk -v m="$m" -v f="$f" '$1 == m && index(f, $2) == 1 {found=1} END {exit !found}' || echo "$f"; done)
  if [ -n "$bad" ]; then diff=$((diff + 1)); echo "abi-body-gate: $m differs: $bad"; else echo "abi-body-gate: $m differs only in allowlisted functions"; fi
done
echo "abi-body-gate: modules $n (expected $want), checked $ok, check-failed $failed, with differences $diff"
[ "$n" -eq "$want" ] && [ "$failed" -eq 0 ] && [ "$ok" -eq "$n" ] && [ "$diff" -eq 0 ]
