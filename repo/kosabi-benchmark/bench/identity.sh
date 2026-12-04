#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# identity.sh <generated-build-dir> <out.json> [Gradle arguments...]: a clean build (`clean`, then
# `compileKotlin compileJava`) and the SHA-256 of every class file (class_hashes.py). Compare two
# outputs with compare_hashes.py, for example a Kosabi build against the stock build.
set -u
DIR=${1:?generated build dir}; OUT=${2:?out.json}; shift 2
HERE=$(cd "$(dirname "$0")" && pwd)
G=${GRADLE:-gradle}
OUT=$(cd "$(dirname "$OUT")" && pwd)/$(basename "$OUT")
cd "$DIR" || exit 1
$G -q clean "$@" >/dev/null 2>&1
KOSABI_REUSE=false $G compileKotlin compileJava -q "$@" > "$OUT.log" 2>&1 || { echo "BUILD FAILED, see $OUT.log"; exit 1; }
python3 "$HERE/class_hashes.py" . "$OUT"
