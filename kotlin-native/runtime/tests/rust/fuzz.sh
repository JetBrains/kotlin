#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#

# Build a host-only libFuzzer executable with the stable Rust compiler.
# Use LLVM clang++ with compiler-rt (Apple's system clang lacks libFuzzer).
set -euo pipefail

if (( $# < 2 )) || [[ -z "$2" ]]; then
    echo "Usage: bash $0 heap|gc|strings OUTPUT_DIR [libFuzzer flags ...]" >&2
    exit 2
fi
target=$1
out=$2/$target
shift 2
case "$target" in
    heap) max=96 ;;
    gc) max=256 ;;
    strings) max=4096 ;;
    *) echo "Unknown fuzz target: $target" >&2; exit 2 ;;
esac

runtime=$(cd "$(dirname "$0")/../../src/rust" && pwd)
compiler=${RUSTC:-rustc}
linker=${CLANGXX:-clang++}
flags=()
case "$(uname -s)" in
    Darwin) flags+=(-isysroot "$(xcrun --show-sdk-path)" -Wl,-dead_strip) ;;
    Linux) flags+=(-Wl,--gc-sections -lpthread -ldl -lm) ;;
    *) echo "This runner requires macOS or Linux" >&2; exit 2 ;;
esac

mkdir -p "$out/corpus" "$out/artifacts"
# The stock runtime is a no_std bitcode library. Use the same host fixtures
# as rustc --test, without registering the ordinary unit tests as entry points.
# Discard unreachable Kotlin exports before the coverage tables can retain
# them. Instrument the Rust functions before linking the sanitizer runtime.
KONAN_FUZZ_TARGET=$target "$compiler" --edition=2021 --crate-name=konan_fuzz \
    --crate-type=staticlib --cfg test --cfg fuzzing -A dead_code -A unused_imports \
    -Copt-level=2 -Ccodegen-units=1 -Cdebuginfo=1 -Cpanic=abort \
    -Cdebug-assertions=yes -Coverflow-checks=yes \
    -Cpasses=internalize,globaldce,forceattrs,sancov-module,asan \
    -Cllvm-args=-internalize-public-api-list=LLVMFuzzerTestOneInput \
    -Cllvm-args=-force-attribute=sanitize_address \
    -Cllvm-args=-sanitizer-coverage-level=3 -Cllvm-args=-sanitizer-coverage-inline-8bit-counters \
    -Cllvm-args=-sanitizer-coverage-pc-table -Cllvm-args=-sanitizer-coverage-trace-compares \
    "$runtime/lib.rs" -o "$out/runtime.a"
"$linker" -fsanitize=fuzzer,address "$out/runtime.a" "${flags[@]}" -o "$out/fuzz"
exec "$out/fuzz" "$out/corpus" -artifact_prefix="$out/artifacts/" \
    -runs=10000 -max_len="$max" -len_control=0 -timeout=15 "$@"
