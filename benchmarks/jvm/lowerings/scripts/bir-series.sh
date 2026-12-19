#!/bin/bash
# Usage: bir-series.sh <argfile> <iterations> <output.tsv>
# The measurement series for lowering on BIR: the modes alternate between iterations.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
uptime > "$3.load"
"$here/run-bench.sh" "$1" "$2" "$3" \
    - \
    kotlin.bir.lowering=true \
    kotlin.bir.lowering=true,kotlin.bir.islands=false \
    kotlin.bir.lowering=true,kotlin.bir.index=false \
    kotlin.bir.lowering=true,kotlin.bir.backrefs=false \
    kotlin.bir.lowering=true,kotlin.bir.index=false,kotlin.bir.backrefs=false \
    kotlin.bir.lowering=true,kotlin.bir.reuse=false \
    kotlin.ir.lowering.skip=carry \
    kotlin.bir.lowering=true,kotlin.ir.lowering.skip=carry
uptime >> "$3.load"
