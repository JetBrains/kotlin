#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#

# Set LLVM_BIN to the host LLVM 21 bin directory. The system C++ driver
# links the host's exception ABI and standard library.
set -euo pipefail

: "${LLVM_BIN:?Set LLVM_BIN to the host LLVM 21 bin directory}"
tests=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d "${TMPDIR:-/tmp}/konan-unwind.XXXXXXXX")
trap 'rm -rf "$work"' EXIT

# Keep the initial module unoptimized but allow opt to inline the catch.
"$LLVM_BIN/clang++" -std=c++17 -fPIC -O0 -Xclang -disable-O0-optnone -S -emit-llvm \
    "$tests/UnwindProbe.cpp" -o "$work/probe.ll"
# The runtime fragment normally inherits the Kotlin module's target.
sed -n '/^target /p' "$work/probe.ll" > "$work/unwind.ll"
cat "$tests/../../src/rust/unwind.ll" >> "$work/unwind.ll"
"$LLVM_BIN/llvm-link" "$work/probe.ll" "$work/unwind.ll" -o "$work/linked.bc"
"$LLVM_BIN/opt" '-passes=default<O2>' "$work/linked.bc" -o "$work/optimized.bc"

for mode in linked optimized; do
    echo "typed catch $mode"
    "$LLVM_BIN/llc" -relocation-model=pic -filetype=obj "$work/$mode.bc" -o "$work/$mode.o"
    "${CXX:-c++}" "$work/$mode.o" -o "$work/$mode"
    "$work/$mode"
done
