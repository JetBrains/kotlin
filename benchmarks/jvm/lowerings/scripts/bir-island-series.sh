#!/bin/bash
# Usage: bir-island-series.sh <argfile> <iterations> <output.tsv> <lowering> [<mode>...]
# The measurement series for one lowering that is converted to BIR on its own: IR, BIR, and BIR without the index
# alternate between iterations, followed by the extra modes. All other lowerings stay on IR.
# Tabulate with: bir-table.py <output.tsv> <warmup> <lowering> "<bir island <lowering> convert in>" \
#   "<bir island <lowering> index build>" "<bir island <lowering> convert out>"
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
argfile="$1"; iterations="$2"; output="$3"; lowering="$4"; shift 4
island="kotlin.bir.lowering=true,kotlin.bir.islands=$lowering,kotlin.bir.tail=false"
uptime > "$output.load"
"$here/run-bench.sh" "$argfile" "$iterations" "$output" - "$island" "$island,kotlin.bir.index=false" "$@"
uptime >> "$output.load"
