#!/bin/bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
set -euo pipefail

src=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$src/../../../../../.." && pwd)
out=${1:?Usage: build.sh OUTPUT [TARGET]}
target=${2:-ios_arm64}
compiler=${KONANC:-"$root/kotlin-native/dist/bin/konanc"}
mkdir -p "$out"

"$compiler" -target "$target" -produce library "$src/Algorithms.kt" -o "$out/Mobile"
link() {
    local linker=${3:-$compiler}
    mkdir -p "$out/$1"
    "$linker" -target "$target" -opt -produce framework -Xinclude="$out/Mobile.klib" \
        -Xbinary=gc=cms -Xbinary=rustRuntime="$2" -Xbinary=bundleId=org.jetbrains.bench.mobile \
        -o "$out/$1/Mobile"
}
link cpp false &
cpp=$!
link rust true &
rust=$!
result=0
wait "$cpp" || result=1
wait "$rust" || result=1
if (( result )); then exit 1; fi
cmp "$out/cpp/Mobile.framework/Headers/Mobile.h" "$out/rust/Mobile.framework/Headers/Mobile.h"
if [[ -n "${PRIOR_KONANC:-}" ]]; then
    link prior true "$PRIOR_KONANC"
    cmp "$out/cpp/Mobile.framework/Headers/Mobile.h" "$out/prior/Mobile.framework/Headers/Mobile.h"
fi
