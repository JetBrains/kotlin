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

compile() {
    "$compiler" "$tests/FinalizerProbe.kt" -library "$work/probe.klib" -linker-option "$work/probe.o" \
        -Xbinary=rustRuntime=true -Xbinary=gc=cms -o "$work/probe" "$@"
}

for runLoop in true false; do
    echo "objcDisposeWithRunLoop=$runLoop"
    compile -opt "-Xbinary=objcDisposeWithRunLoop=$runLoop" -Xbinary=objcDisposeOnMain=true
    "$work/probe.kexe"
done

echo "worker-only disposal"
compile -opt -Xbinary=objcDisposeOnMain=false
"$work/probe.kexe" --worker-only

echo "checked disposal"
compile -g -Xbinary=runtimeAssertionsMode=panic -Xbinary=checkStateAtExternalCalls=true -Xbinary=objcDisposeOnMain=true
"$work/probe.kexe"
