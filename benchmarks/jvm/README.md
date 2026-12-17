# Uncached kotlinx.coroutines JVM compilation

This benchmark measures the complete `compileKotlinJvm` task for the production sources of `kotlinx-coroutines-core`. It compiles 169 files (34,421 lines) and disables Gradle build caching, configuration caching, and Kotlin incremental compilation. Gradle may still configure other multiplatform targets; the requested compile task is JVM production only.

## Pinned inputs

- Kotlin compiler source commit: `1a55f59a5ddea98099850b2173b16fcc5e730bd9`, version `2.5.255-SNAPSHOT` (including the working-tree changes under test).
- kotlinx.coroutines commit: `8de702c6c9d4767607f43e6228825c60ae1c6841` from `https://github.com/Kotlin/kotlinx.coroutines.git`.
- Environment: Gradle `8.14.4`, JDK `21.0.8`, macOS `26.6.2` arm64.

## Prepare the temporary clone

Publish the compiler snapshot to Maven Local:

```shell
./gradlew -Dbuild_snapshot_train=true -Pskip_snapshot_checks :kotlin-compiler-embeddable:publishToMavenLocal
```

Clone and pin kotlinx.coroutines, then apply the benchmark-only compatibility patch:

```shell
git clone https://github.com/Kotlin/kotlinx.coroutines.git "$TMPDIR/kotlinx-coroutines"
git -C "$TMPDIR/kotlinx-coroutines" checkout 8de702c6c9d4767607f43e6228825c60ae1c6841
cd "$TMPDIR/kotlinx-coroutines"
git apply --check --unidiff-zero /path/to/kotlin/benchmarks/jvm/coroutines-benchmark.patch
git apply --unidiff-zero /path/to/kotlin/benchmarks/jvm/coroutines-benchmark.patch
```

The patch points the checkout at Maven Local and the compiler snapshot, disables ABI validation and warning-as-error checks, removes `watchosArm32`, and excludes benchmark/JavaFX modules. It is only for the temporary clone. The comparison command below builds only the JVM production task.

## Run the comparison

Use `benchmarks/jvm/coroutines-benchmark.init.gradle` from this repository. It replaces inherited backend/perf flags with exactly one value and reports the `compileKotlinJvm` task duration. On the first invocation after publishing a changed snapshot, add `--refresh-dependencies` once.

```shell
./gradlew --no-daemon --no-configuration-cache --no-build-cache --console=plain \
  -I /path/to/kotlin/benchmarks/jvm/coroutines-benchmark.init.gradle \
  -Dbuild_snapshot_train=true -Pskip_snapshot_checks -Pkotlin.incremental=false \
  '-Pkotlin.daemon.jvmargs=-Xmx3g -Dbenchmark.compiler.snapshot=final' \
  -PbenchmarkBackendThreads=1 \
  :kotlinx-coroutines-core:clean :kotlinx-coroutines-core:compileKotlinJvm
```

Run the candidate with `-PbenchmarkBackendThreads=0` (automatic per-core backend parallelism); the init script also defaults to `0`. To capture compiler phase statistics, add `-PbenchmarkPerfPath=$TMPDIR/coroutines-perf.json`; profiling can perturb task timing, so omit it for the throughput comparison. The `hasErrors` field in a parallel `-Xdump-perf` report is a performance-phase finalization marker, not a compilation diagnostic; the serial report and Gradle output are authoritative for diagnostics. `-PbenchmarkKmpParser=true` enables an optional parser experiment; it was slower in this comparison (`7.462 s` vs. `7.280 s`) and is not part of the measured candidate.

## Result

After two warm-up compiles, three alternating clean, unprofiled runs per setting gave median task duration of `8.277 s` with one backend thread (`8.277`, `8.294`, `8.225`) and `7.533 s` with automatic backend parallelism (`7.341`, `7.570`, `7.533`). That is `1.099×` throughput, or `9.0%` less compile time. All eight clean builds succeeded, and the saved JVM class directories were byte-for-byte identical.

A separate serial phase profile showed frontend analysis dominating the task, so backend parallelism alone cannot reach `2×`. The optional KMP parser experiment did not improve the measured timing, and a temporary FIR worker-pool prototype was reverted after its small end-to-end gain did not justify the shared-session complexity. The final measured result does not meet the requested `2×` target.
