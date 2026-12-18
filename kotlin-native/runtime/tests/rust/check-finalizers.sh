#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#

# On Apple Silicon, build the host Kotlin/Native distribution with Rust enabled
# as described in runtime/src/rust/README.md. Run this from the checkout with
# bash kotlin-native/runtime/tests/rust/check-finalizers.sh
# This uses the Xcode command line tools and pumps Core Foundation in a CLI
# process. It needs neither a GUI session nor prebuilt platform libraries.
set -euo pipefail

tests=$(cd "$(dirname "$0")" && pwd)
compiler=${KONANC:-"$tests/../../../dist/bin/konanc"}
interop=${CINTEROP:-"$(dirname "$compiler")/cinterop"}
work=$(mktemp -d "${TMPDIR:-/tmp}/konan-finalizers.XXXXXXXX")
trap 'rm -rf "$work"' EXIT

xcrun clang -O2 -c "$tests/FinalizerProbe.m" -o "$work/probe.o"
"$interop" -header "$tests/FinalizerProbe.h" -pkg probe -o "$work/probe"

for runLoop in true false; do
    echo "objcDisposeWithRunLoop=$runLoop"
    "$compiler" "$tests/FinalizerProbe.kt" -opt -library "$work/probe.klib" -linker-option "$work/probe.o" \
        -Xbinary=rustRuntime=true -Xbinary=gc=cms "-Xbinary=objcDisposeWithRunLoop=$runLoop" -o "$work/probe-$runLoop"
    "$work/probe-$runLoop.kexe"
done
