#!/usr/bin/env bash
#
# Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
# Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
#
# reproduce.sh [<blocks> <timed runs per block>]: the whole measurement on a fresh clone, end to end (default 3 3,
# the protocol of the published numbers: per block and configuration a fresh daemon, one warm-up build, then the
# timed builds). Steps: Kosabi jars -> one online stock build -> stand-ins -> identity -> inline-body gate ->
# standard library check -> interleaved timing -> $WORK/results.md.
# Env: WORK (default repo/kosabi-benchmark/work), KOSABI_SOURCE=fetch (default: the pinned release, fetch-kosabi.sh)
# or build (from source: KOSABI_BUCK2=<meta/buck2 checkout at d180ec93ffed>, or a fresh clone), CONFIGS (default:
# stock and Kosabi, warm and with the build cache), GRADLE_ARGS, JAVA_HOME (JDK 21), KOSABI_DAEMON_JVMARGS (the Gradle
# daemon's JVM arguments for every build, stock and Kosabi alike; default: daemon.jvmargs, the settings of the
# published numbers: a 64 GB Gradle daemon and a 32 GB Kotlin daemon). See the README's Environment section.
set -euo pipefail
BLOCKS=${1:-3}; RUNS=${2:-3}
HERE=$(cd "$(dirname "$0")" && pwd); ROOT=$(cd "$HERE/../../.." && pwd); cd "$ROOT"
WORK=${WORK:-$HERE/../work}; mkdir -p "$WORK"; WORK=$(cd "$WORK" && pwd)
export KOSABI_INPUTS=${KOSABI_INPUTS:-$HOME/.cache/kosabi-inputs}
log() { echo "[reproduce $(date -u +%H:%M:%S)] $*"; }
export KOSABI_DAEMON_JVMARGS=${KOSABI_DAEMON_JVMARGS:-$(cat "$HERE/daemon.jvmargs")}
log "Gradle daemon JVM arguments: $KOSABI_DAEMON_JVMARGS"

# 1. Kosabi
if [ "${KOSABI_SOURCE:-fetch}" = build ]; then
  BUCK2=${KOSABI_BUCK2:-$WORK/buck2}
  if [ ! -d "$BUCK2/.git" ]; then
    git clone --filter=blob:none --no-checkout https://github.com/meta/buck2 "$BUCK2"
    git -C "$BUCK2" checkout -q d180ec93ffedc3fd1c6282f3d3996ce9e2f8084b
  fi
  log "building Kosabi from $BUCK2"; "$HERE/build-kosabi.sh" "$BUCK2" "$WORK/kosabi"
else
  log "fetching Kosabi"; "$HERE/fetch-kosabi.sh" "$WORK/kosabi"
fi
export KOSABI_JARS=$WORK/kosabi KOSABI_PLUGIN_JARS=$(cat "$WORK/kosabi/plugin-classpath.txt")

# 2. Build arguments; the Kosabi configuration with or without the explicit types of the flat-mode change
if [ -z "${GRADLE_ARGS:-}" ]; then
  GRADLE_ARGS="-x test"
  [ "$(uname)" = Darwin ] || GRADLE_ARGS="$GRADLE_ARGS -x :wasm:wasm.debug.browsers:nodeSetup -x :wasm:wasm.debug.browsers:npmSetup -x :wasm:wasm.debug.browsers:npmInstall -x :wasm:wasm.debug.browsers:npmBuild"
fi
export GRADLE_ARGS
if grep -q 'val pathInterner: com.intellij.util.containers.Interner<String>' build-common/src/org/jetbrains/kotlin/incremental/LookupStorage.kt; then
  K=kosabi; log "explicit types present: flat modes"
else
  K=kosabi-noet; log "no explicit types: flat modes with the affected projects chained"
fi
CONFIGS=${CONFIGS:-stock $K stock-cache $K-cache}

# 3. One online stock build and the stand-ins (whose header tool resolves its own dependencies) fill the Gradle user
# home; everything after them runs offline.
log "online stock build"; ./gradlew "-Dorg.gradle.jvmargs=$KOSABI_DAEMON_JVMARGS" -q :kotlin-compiler:dist $GRADLE_ARGS > "$WORK/online.log" 2>&1

# 4. Stand-ins
log "stand-ins"; "$HERE/make_headers.sh" "$WORK/headers" "$WORK/kosabi/kosabi-gradle-plugin.jar"
export OFFLINE=1

# 5. Identity
log "identity: stock"; "$HERE/identity.sh" stock "$WORK/id-stock.json"
log "identity: $K"; "$HERE/identity.sh" "$K" "$WORK/id-kosabi.json"
python3 "$HERE/compare_hashes.py" "$WORK/id-stock.json" "$WORK/id-kosabi.json" | grep -v '^   ' | tee "$WORK/identity.txt"
grep -q 'differ 0;' "$WORK/identity.txt" || { echo "reproduce: class files differ" >&2; exit 1; }

# 6. Kept inline bodies and the standard library (on the Kosabi build of step 5)
I=$KOSABI_INPUTS
export STDLIB_CHECK_CP=$I/asm-9.7.jar:$I/asm-tree-9.7.jar:$I/kotlin-metadata-jvm-2.5.20-dev-6103.jar:$I/kotlin-stdlib-2.5.20-dev-6103.jar
log "inline-body gate"; ROOT=$ROOT OUT=$WORK/abi-body "$HERE/abi-body-gate.sh" 156 | tail -2 | tee "$WORK/abi-body.txt"
log "standard library check"
STDLIB_CHECK_ALL=1 STDLIB_CHECK_NO_SMAP=1 STDLIB_CHECK_NO_LINES=1 "$HERE/stdlib-api-check/run.sh" \
  "$(ls libraries/stdlib/build/libs/kotlin-stdlib-[0-9]*-SNAPSHOT.jar | head -1)" libraries/stdlib/build/kosabi/jvm/abi.jar \
  | grep 'different bytecode' | tee "$WORK/stdlib.txt"

# 7. Timing
log "timing: $BLOCKS blocks x $RUNS runs: $CONFIGS"
CFG_DIR=$HERE/bench/configs OUT=$WORK/bench KIT=$HERE "$HERE/bench/bench2.sh" repro "$BLOCKS" "$RUNS" $CONFIGS > "$WORK/bench.log"

# 8. Results
python3 - "$WORK" $CONFIGS > "$WORK/results.md" <<'PY'
import collections, statistics, sys
work, cfgs = sys.argv[1], sys.argv[2:]
rows = [l.rstrip("\n").split("\t") for l in open(f"{work}/bench/runs_repro.tsv") if not l.startswith("#")]
t, bad = collections.defaultdict(list), collections.Counter()
for r in rows:
    if r[4] != "0": bad[r[1]] += 1
    elif r[8] == "timed": t[r[1]].append(int(r[5]) / 1000)
med = {c: statistics.median(t[c]) for c in cfgs if t[c]}
print("| Configuration | Median | Range | vs stock | Failed builds |\n|---|---|---|---|---|")
for c in cfgs:
    if c not in med: continue
    base = med.get("stock-cache" if c.endswith("-cache") else "stock")
    print(f"| {c} | {med[c]:.1f} s | {min(t[c]):.1f}-{max(t[c]):.1f} s | {base / med[c]:.2f}x | {bad[c]} |")
print()
for f in ("identity.txt", "abi-body.txt", "stdlib.txt"):
    print(open(f"{work}/{f}").read().strip())
PY
cat "$WORK/results.md"
