#!/bin/bash
# Usage: corpus-args.sh <output.args>
# Writes a compiler argument file for the sources in ../corpus, a small set of nested constructs that the modules
# compiled by the benchmark do not cover well. Needs the benchmark classpath written by build-bench.sh.
set -euo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
stdlib="$(tr ':' '\n' < "$here/build/bench-classpath.txt" | grep '/kotlin-stdlib-[^/]*\.jar$' | head -1)"
{
    echo "-no-stdlib"
    echo "-no-reflect"
    echo "-classpath"
    echo "$stdlib"
    echo "-module-name"
    echo "corpus"
    find "$here/corpus" -name '*.kt' -o -name '*.java' | sort
} > "$1"
