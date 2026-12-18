#!/bin/bash
# Builds the compiler classes and writes the benchmark classpath file.
set -euo pipefail
cd "$(dirname "$0")/../../../.."
JAVA_HOME="${BENCH_JAVA_HOME:-$HOME/Library/Java/JavaVirtualMachines/jbr-21.0.8/Contents/Home}" ./gradlew \
    :benchmarks:jvm:lowerings:writeBenchClasspath -Pkotlin.native.internalServer.wholeXcode=false --no-build-cache -q < /dev/null 2>&1 \
    | grep -v "Do you agree\|ATTENTION REQUIRED\|Most probably you're\|for providing some\|You can read more\|^$" || true
