#!/bin/bash
# abi-body-check.sh <module dir> (env ROOT = the kotlin checkout, OUT = a scratch dir): compare the module's Kosabi ABI jar with its real Kotlin classes (inline bodies + $default stubs).
ROOT=${ROOT:?}; OUT=${OUT:?}
# The check needs STDLIB_CHECK_CP (asm, asm-tree, kotlin-metadata-jvm, kotlin-stdlib jars) and a JDK >= 17 javac; refuse to run without them.
: "${STDLIB_CHECK_CP:?abi-body-check: set STDLIB_CHECK_CP=<asm>:<asm-tree>:<kotlin-metadata-jvm>:<kotlin-stdlib>}"
for j in $(echo "$STDLIB_CHECK_CP" | tr : " "); do [ -f "$j" ] || { echo "abi-body-check: missing $j" >&2; exit 3; }; done
"${JAVA_HOME:+$JAVA_HOME/bin/}javac" -version 2>&1 | grep -qE "javac (1[7-9]|[2-9][0-9])" || { echo "abi-body-check: JAVA_HOME must be a JDK >= 17" >&2; exit 3; }
m=${1:?}; key=$(echo "$m" | tr / _)
real=${OUT:?}/real/$key.jar; mkdir -p ${OUT:?}/real ${OUT:?}/out
[ -d $ROOT/$m/build/classes/kotlin/main ] || exit 0
(cd $ROOT/$m/build/classes/kotlin/main && /usr/local/fbprojects/packages/java-runtime/impl/21/bin/jar cf "$real" .) || exit 0
STDLIB_CHECK_ALL=1 STDLIB_CHECK_NO_SMAP=1 STDLIB_CHECK_NO_LINES=1 "$(dirname "$0")"/stdlib-api-check/run.sh $ROOT/$m/build/kosabi/abi.jar "$real" > ${OUT:?}/out/$key.txt 2>&1
diffs=$(grep -E '^public inline functions with different bytecode' ${OUT:?}/out/$key.txt | grep -o '[0-9]*$')
counts=$(grep -oE '^classes .*inline functions [0-9]+/[0-9]+' ${OUT:?}/out/$key.txt | grep -oE 'inline functions [0-9]+/[0-9]+')
# Fail closed: a check that did not run (missing STDLIB_CHECK_CP jars, a javac older than 17, ...) must not read as 0.
if [ -z "$diffs" ] || [ -z "$counts" ]; then
  echo "$m CHECK-FAILED see ${OUT:?}/out/$key.txt"
  exit 2
fi
echo "$m $diffs $counts"
