# Uncached kotlinx.coroutines JVM compilation

This benchmark measures the complete `compileKotlinJvm` task for the production sources of `kotlinx-coroutines-core`. It compiles 169 files (34,421 lines) and disables Gradle build caching, configuration caching, and Kotlin incremental compilation. Gradle may still configure other multiplatform targets; the requested compile task is JVM production only.

## Pinned inputs

- Kotlin compiler base: `1a55f59a5ddea98099850b2173b16fcc5e730bd9`, version `2.5.255-SNAPSHOT`. The backend-default checkpoint is `3de57836c8e`.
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

The patch points the checkout at Maven Local and the compiler snapshot, disables ABI validation and warning-as-error checks, removes `watchosArm32`, excludes benchmark/JavaFX modules and removes one incompatible `@BuilderInference` annotation from `Deprecated.kt`. Use the same patched clone for all runs. The comparison command builds only the JVM production task.

## Run the comparison

Use `benchmarks/jvm/coroutines-benchmark.init.gradle` from this repository. It replaces inherited backend/perf flags and reports the `compileKotlinJvm` task duration. On the first invocation after publishing a changed snapshot, add `--refresh-dependencies` once.

```shell
./gradlew --no-daemon --no-configuration-cache --no-build-cache --console=plain \
  -I /path/to/kotlin/benchmarks/jvm/coroutines-benchmark.init.gradle \
  -Dbuild_snapshot_train=true -Pskip_snapshot_checks -Pkotlin.incremental=false \
  '-Pkotlin.daemon.jvmargs=-Xmx3g -Dbenchmark.compiler.snapshot=final' \
  -PbenchmarkBackendThreads=1 \
  :kotlinx-coroutines-core:clean :kotlinx-coroutines-core:compileKotlinJvm
```

Run the candidate with `-PbenchmarkBackendThreads=0` (automatic per-core backend parallelism); the init script also defaults to `0`. Keep the default parser for all comparisons.

For multiple builds of the same snapshot version, save each publication before publishing the next one. For example, after publishing the serial baseline:

```shell
repo=$(mktemp -d)
artifact=org/jetbrains/kotlin/kotlin-compiler-embeddable
mkdir -p "$repo/$artifact"
cp -R ~/.m2/repository/"$artifact"/2.5.255-SNAPSHOT "$repo/$artifact/"
```

Pass `-PbenchmarkCompilerRepository="$repo"` with the corresponding repository for each build. The init script restricts only the compiler artifact to that repository and prints the selected source. Once dependencies are available, add `--offline` and `-Pkotlin.compiler.execution.strategy=daemon`. Replace the example `kotlin.daemon.jvmargs` above with `"-Pkotlin.daemon.jvmargs=-Xmx3g -Xlog:class+load=info:file=$repo/compiler-%p.log"`. Check the `org.jetbrains.kotlin.cli.jvm.K2JVMCompiler` source in each log against the expected JAR; `%p` records the compiler process ID.

- Warm: replace `--no-daemon` with `--daemon`. Use one distinct repository path per build and verify one compiler process per build throughout the series.
- Cold: use `--no-daemon` and a new copy of the corresponding repository at a distinct path for every sample. Verify a new compiler process each time. `--no-daemon` alone controls Gradle, not Kotlin.

Measure phases separately with `-PbenchmarkPerfPath=$TMPDIR/coroutines-perf.json` and read `analysisStats.nanos`. For CPU sampling on macOS, use `-PbenchmarkProfileCommand='<libasyncProfiler.dylib>:event=cpu,interval=1ms,threads,start:<snapshot-dir>'`. Omit both options for task timing. `backendStats.nanos` sums overlapping worker measurements and can exceed the task duration. Do not sum the phase times to estimate wall time.

Check the Gradle exit status and compiler diagnostics directly. Compare the `w: file:` lines and use `diff -qr` on saved copies of `kotlinx-coroutines-core/build/classes/kotlin/jvm/main` before the next clean.

## Backend checkpoint

After two warm-up compiles, three alternating clean, unprofiled runs per setting gave median task duration of `8.277 s` with one backend thread (`8.277`, `8.294`, `8.225`) and `7.533 s` with automatic backend parallelism (`7.341`, `7.570`, `7.533`). That is `1.099×` throughput, or `9.0%` less compile time. All eight clean builds succeeded, and the saved JVM class directories were byte-for-byte identical.

Longer testing exposed intermittent class-file differences in the unguarded parallel backend. Cross-file inlining could construct two output visitors for the same IR class. Both parallel builds below synchronize `ClassCodegen` creation per class.

## Full compilation after analysis changes

Compare three builds: the checkpoint with one backend thread, the checkpoint with only the `ClassCodegen` fix and automatic threads, and the full candidate with automatic threads. The candidate reduces temporary allocations in call resolution, inference and data flow, indexes package callable names, and avoids redundant checker and symbol lookups. It also fixes backend phase reporting and executor cleanup. Rotate through all six build orders. These are medians of the complete clean task, not Gradle startup or just frontend time.

| Compiler JVM | Samples per build | Serial | Parallel, fix only | Full candidate | Throughput vs serial |
| --- | ---: | ---: | ---: | ---: | ---: |
| Cold | 6 | 8.7355 s | 7.9180 s | 7.8240 s | 1.12× |
| Warm, after 27 full compiles per build | 12 | 1.5570 s | 1.2250 s | 1.1805 s | 1.32× |

Separate phase profiles measured the following median analysis times:

| Compiler JVM | Samples per build | Serial | Parallel, fix only | Full candidate |
| --- | ---: | ---: | ---: | ---: |
| Cold | 3 | 4273.9 ms | 4245.6 ms | 4221.1 ms |
| Warm | 6 | 615.7 ms | 626.1 ms | 577.3 ms |

Relative to the guarded parallel build, the candidate reduced warm analysis time by 7.8% and warm task time by 3.6%. The cold analysis difference was just 0.6%, smaller than the observed run-to-run variation. All 135 warm-series builds (including warm-ups) and 27 cold builds succeeded with identical compiler warnings and byte-for-byte identical output directories. The guarded build reported `hasErrors: true` despite success because only workers recorded the backend phase. The candidate also measures module finalization on the main thread and reported `hasErrors: false` throughout.

The `2×` target requires a warm task time of 0.7785 s or a cold time of 4.36775 s. Neither was reached. Compare only within a series: JVM warm-up alone changes the task time by several seconds, even with no compilation outputs reused.
