#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#

set -euo pipefail

tests=$(cd "$(dirname "$0")" && pwd)
compiler=${KONANC:-"$tests/../../../dist/bin/konanc"}
work=$(mktemp -d "${TMPDIR:-/tmp}/konan-runtime.XXXXXXXX")
trap 'rm -rf "$work"' EXIT

if [[ $# -gt 1 ]] || [[ $# -eq 1 && "$1" != "--benchmark" && "$1" != "--benchmark-cms" ]]; then
    echo "Usage: bash $0 [--benchmark | --benchmark-cms]" >&2
    exit 2
fi

# Check diagnostics too. Accidentally accepting an unknown binary option
# would make the comparison run the same runtime twice.
if "$compiler" "$tests/RuntimeSmoke.kt" -Xbinary=rustRuntime=true -Xbinary=gc=noop \
        -o "$work/conflict" >"$work/conflict.log" 2>&1 ||
        ! grep -q 'Rust runtime supports only concurrent' "$work/conflict.log"; then
    cat "$work/conflict.log" >&2
    exit 1
fi

compile_pair() {
    local source=$1 label=$2
    shift 2
    local runtime
    for runtime in cpp rust; do
        local output="$work/$label-$runtime"
        local flags=(-opt)
        if [[ $runtime == rust ]]; then flags+=(-Xbinary=rustRuntime=true); fi
        "$compiler" "$tests/$source.kt" "${flags[@]}" "$@" -o "$output"
    done
}

run_pair() {
    compile_pair "$@"
    local label=$2 runtime
    for runtime in cpp rust; do
        local output="$work/$label-$runtime"
        echo "$label $runtime"
        "$output.kexe" ${benchmark:+"$benchmark"} | tee "$output.log"
        grep -qx OK "$output.log"
        awk '/checksum=/ { print $1, $NF }' "$output.log" >"$output.checksums"
    done
    diff -u "$work/$label-cpp.checksums" "$work/$label-rust.checksums"
}

benchmark=${1:-}
if [[ $benchmark == --benchmark-cms ]]; then
    compile_pair ConcurrentGC concurrent
    # Alternate which runtime goes first. Measure fresh processes, with the
    # same three warmups and thirty timed epochs in each process.
    for round in {1..10}; do
        order=(cpp rust)
        if (( round % 2 == 0 )); then order=(rust cpp); fi
        for runtime in "${order[@]}"; do
            log="$work/$runtime-$round.log"
            "$work/concurrent-$runtime.kexe" --benchmark >"$log"
            grep -qx OK "$log"
        done
    done
    for runtime in cpp rust; do
        echo "$runtime medians across ten runs"
        awk '
            /p50=/ {
                for (i = 3; i <= 4; i++) {
                    split($i, a, "=")
                    print $1 "_" a[1], a[2]
                }
            }
            /^worker_iterations_per_second_during_gc=/ { split($1, a, "="); print a[1], a[2] }
        ' "$work/$runtime"-*.log | LC_ALL=C sort -k1,1 -k2,2n | awk '
            $1 != metric { metric = $1; n = 0 }
            ++n == 5 { lower = $2 }
            n == 6 { printf "%s=%.1f\n", metric, (lower + $2) / 2 }
        '
    done
    exit 0
fi

run_pair ConcurrentGC concurrent
run_pair LargeTransferSmoke large-transfer
run_pair GCServices services
run_pair ThreadLifecycle lifecycle
run_pair ThreadStateSmoke thread-state
run_pair WorkerDispatch dispatch
run_pair WorkerFutures futures
run_pair ExceptionInterop exceptions
run_pair GCStatistics statistics
run_pair RuntimeSmoke adaptive
run_pair Intrinsics intrinsics
if [[ -n $benchmark ]]; then
    run_pair RuntimeSmoke stop-the-world -Xbinary=gc=stwms -Xbinary=gcMarkSingleThreaded=true -Xbinary=concurrentWeakSweep=false
    run_pair RuntimeSmoke manual -Xbinary=gcSchedulerType=manual
else
    run_pair RuntimeProperties properties -Xbinary=gc=cms
    # Exercise duration conversions, native waits and callbacks with
    # runnable/native state checks enabled at every external call.
    echo "services rust debug"
    "$compiler" "$tests/GCServices.kt" -g -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
            -Xbinary=checkStateAtExternalCalls=true -o "$work/services-debug"
    "$work/services-debug.kexe"
    "$work/services-debug.kexe" --nested-collection
    "$work/services-rust.kexe" --nested-collection
    "$work/services-debug.kexe" --graceful-stop
    "$work/services-rust.kexe" --graceful-stop
    echo "large-transfer rust debug"
    "$compiler" "$tests/LargeTransferSmoke.kt" -g -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
            -Xbinary=checkStateAtExternalCalls=true -o "$work/large-transfer-debug"
    "$work/large-transfer-debug.kexe"
    echo "lifecycle rust debug"
    "$compiler" "$tests/ThreadLifecycle.kt" -g -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
            -Xbinary=checkStateAtExternalCalls=true -o "$work/lifecycle-debug"
    "$work/lifecycle-debug.kexe"
    echo "thread-state rust debug"
    "$compiler" "$tests/ThreadStateSmoke.kt" -g -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
            -Xbinary=checkStateAtExternalCalls=true -o "$work/thread-state-debug"
    "$work/thread-state-debug.kexe"
    echo "dispatch rust debug"
    "$compiler" "$tests/WorkerDispatch.kt" -g -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
            -Xbinary=checkStateAtExternalCalls=true -o "$work/dispatch-debug"
    "$work/dispatch-debug.kexe"
    echo "futures rust debug"
    "$compiler" "$tests/WorkerFutures.kt" -g -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
            -Xbinary=checkStateAtExternalCalls=true -o "$work/futures-debug"
    "$work/futures-debug.kexe" --rust-only
    "$work/futures-rust.kexe" --rust-only
    echo "exceptions rust debug"
    "$compiler" "$tests/ExceptionInterop.kt" -g -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
            -Xbinary=checkStateAtExternalCalls=true -o "$work/exceptions-debug"
    "$work/exceptions-debug.kexe"
    echo "statistics rust debug"
    "$compiler" "$tests/GCStatistics.kt" -g -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
            -Xbinary=checkStateAtExternalCalls=true -Xruntime-logs=gc=debug -o "$work/statistics-debug"
    if ! "$work/statistics-debug.kexe" --check-logs 2>"$work/statistics.log" ||
            ! grep -q 'Pausing the mutators until epoch' "$work/statistics.log" ||
            ! grep -q 'Mutators pause time #2' "$work/statistics.log" ||
            ! grep -q 'Finalization is done' "$work/statistics.log"; then
        tail -100 "$work/statistics.log" >&2
        exit 1
    fi
    echo "statistics rust stop-the-world"
    "$compiler" "$tests/GCStatistics.kt" -opt -Xbinary=rustRuntime=true -Xbinary=gc=stwms \
            -Xbinary=gcMarkSingleThreaded=true -Xbinary=concurrentWeakSweep=false -o "$work/statistics-stw"
    "$work/statistics-stw.kexe" --stw
    for policy in manual aggressive; do
        echo "scheduler rust $policy"
        "$compiler" "$tests/RuntimeSmoke.kt" -g -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
                -Xbinary=checkStateAtExternalCalls=true -Xruntime-logs=gc=info \
                "-Xbinary=gcSchedulerType=$policy" -o "$work/$policy"
        if ! "$work/$policy.kexe" 2>"$work/$policy.log" ||
                ! grep -iq "$policy GC scheduler initialized" "$work/$policy.log"; then
            tail -100 "$work/$policy.log" >&2
            exit 1
        fi
    done
    for setting in "concurrentMarkMaxIterations=0" "concurrentWeakSweep=false"; do
        echo "concurrent rust $setting"
        "$compiler" "$tests/ConcurrentGC.kt" -opt -Xbinary=rustRuntime=true -Xbinary=runtimeAssertionsMode=panic \
                "-Xbinary=$setting" -o "$work/fallback"
        "$work/fallback.kexe"
    done
fi
