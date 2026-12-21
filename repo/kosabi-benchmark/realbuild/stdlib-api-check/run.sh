#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# run.sh <substitution jar> <built jar> [ABI jar...]: compiles and runs StdlibApiCheck. Its class path
# (asm, asm-tree, kotlin-metadata-jvm, kotlin-stdlib) comes from STDLIB_CHECK_CP or, by default, from the
# Gradle user home's module cache.
set -eu
HERE=$(cd "$(dirname "$0")" && pwd -P)
C=${GRADLE_USER_HOME:-$HOME/.gradle}/caches/modules-2/files-2.1
pick() { ls "$C"/$1/$2/*/*/$2-*.jar 2>/dev/null | grep -v -e sources -e javadoc | sort -V | tail -1; }
CP=${STDLIB_CHECK_CP:-$(pick org.ow2.asm asm):$(pick org.ow2.asm asm-tree):$(pick org.jetbrains.kotlin kotlin-metadata-jvm):$(pick org.jetbrains.kotlin kotlin-stdlib)}
OUT=$(mktemp -d)
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -nowarn -cp "$CP" -d "$OUT" "$HERE/StdlibApiCheck.java"
"${JAVA_HOME:+$JAVA_HOME/bin/}java" -cp "$CP:$OUT" StdlibApiCheck "$@"
