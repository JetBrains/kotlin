#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#

# Requires a Rust-enabled host distribution and Python 3 for the deadlock
# timeout and binary header check. No platform klibs are needed.
set -euo pipefail

tests=$(cd "$(dirname "$0")" && pwd)
compiler=${KONANC:-"$tests/../../../dist/bin/konanc"}
work=$(mktemp -d "${TMPDIR:-/tmp}/konan-dump.XXXXXXXX")
trap 'rm -rf "$work"' EXIT

for mode in checked optimized; do
    echo "memory dump rust $mode"
    flags=(-opt)
    if [[ $mode == checked ]]; then
        flags=(-g -Xbinary=runtimeAssertionsMode=panic -Xbinary=checkStateAtExternalCalls=true)
    fi
    "$compiler" "$tests/GCDump.kt" "${flags[@]}" -Xbinary=rustRuntime=true -o "$work/dump-$mode"
    python3 - "$work/dump-$mode.kexe" "$work/heap.bin" 3>"$work/heap.bin" <<'PY'
from pathlib import Path
import subprocess
import sys

subprocess.run([sys.argv[1]], pass_fds=(3,), check=True, timeout=60)
data = Path(sys.argv[2]).read_bytes()
magic = b"Kotlin/Native dump "
# Eight waves of four dumps each, including two competing worker dumps.
if not data.startswith(magic) or data.count(magic) != 32:
    raise SystemExit(f"Expected 32 memory dumps, got {data.count(magic)}")
PY
done
