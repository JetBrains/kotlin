#!/bin/bash
# Usage: [KOTLIN_IR_LOWERING_SKIP=carry] [KOTLIN_IR_LOWERING_SKIP_VERIFY=throw] box-tests-N.sh <gradle-log>
# Runs a fixed set of JVM box tests and prints the counts and the failures of the result files written by this run.
# The configuration cache is off because it would keep the environment of the first run.
set -uo pipefail
cd "$(dirname "$0")/../../../.."
start=$(date +%s)
args=()
for d in InlineClasses Coroutines Constants Evaluate Annotations JvmStatic NullCheckOptimization JavaInterop UnsignedTypes MultifileClasses CallableReference Enum Strings NotNullAssertions Ranges Properties Reified SuspendConversion Statics Objects PlatformTypes Jvm8 InnerNested Bridges Functions DefaultArguments Sam FunInterface Lateinit Typealias Classes ControlStructures DelegatedProperty Invokedynamic Traits ToArray SpecialBuiltins When; do
  args+=(--tests "org.jetbrains.kotlin.test.runners.codegen.FirLightTreeBlackBoxCodegenTestGenerated\$Box\$${d}*")
done
args+=(--tests "org.jetbrains.kotlin.test.runners.codegen.FirLightTreeBlackBoxCodegenTestGenerated\$BoxJvm*")
for d in InlineClasses Coroutines Annotations JvmStatic; do
  args+=(--tests "org.jetbrains.kotlin.test.runners.codegen.FirLightTreeBytecodeListingTestGenerated\$${d}*")
done
JAVA_HOME=~/Library/Java/JavaVirtualMachines/jbr-21.0.8/Contents/Home ./gradlew :compiler:jvm.tests:test --no-configuration-cache --rerun "${args[@]}" -Pkotlin.native.internalServer.wholeXcode=false --no-build-cache -q --continue < /dev/null > "$1" 2>&1
echo "gradle exit $?"
START=$start python3 - <<'PY'
import glob,re,os,html
start=int(os.environ['START'])
t=f=e=s=0; failed=[]
for p in glob.glob('compiler/jvm.tests/build/test-results/test/*.xml'):
    if os.path.getmtime(p) < start: continue
    txt=open(p).read()
    m=re.search(r'tests="(\d+)" skipped="(\d+)" failures="(\d+)" errors="(\d+)"',txt[:2000])
    if m:
        t+=int(m[1]); s+=int(m[2]); f+=int(m[3]); e+=int(m[4])
        for mm in re.finditer(r'<testcase name="([^"]+)" classname="([^"]+)"[^>]*>\s*<failure message="([^"]{0,700})', txt):
            failed.append((mm[2].split('.')[-1]+'.'+mm[1], html.unescape(mm[3])[:600].replace('\n',' ')))
print('tests',t,'skipped',s,'failures',f,'errors',e)
for x in sorted(failed): print('  FAILED', x[0], '::', x[1])
PY
