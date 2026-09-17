# Task-backed Kotlin import models - profiling the POC

This directory contains a [gradle-profiler](https://github.com/gradle/gradle-profiler) setup that compares the two ways
`KotlinModelBuilder` can serve Kotlin import models to an IDE:

| mode | Gradle property | what happens per sync |
|---|---|---|
| in-process (default) | `kotlin.importModels.taskBacked=false` | `KotlinImportModelProvider` walks the Kotlin model, resolves configurations, computes compiler arguments - inside the tooling model builder |
| task-backed (POC) | `kotlin.importModels.taskBacked=true` | `generateKotlinImportModels` tasks produce serialized `Result` protobuf files under `build/kotlin/import-models/`; the model builder only reads them |

The "sync" is a Tooling API build action (`KotlinImportModelsAllProjectsBuildAction` / `...ParallelBuildAction` in the
integration tests module) that requests every Kotlin import model of every project of the build, the way IntelliJ IDEA
would. In the task-backed scenarios the action is combined with `tasks = ["generateKotlinImportModels"]`, i.e.
`BuildActionExecuter.forTasks(...)`, so the tasks run before the models are read.

## Files

| file | purpose |
|---|---|
| `import-models.scenarios` | the scenarios (in-process vs task-backed × CC+IP / no IP × no change / source change / build script change / cold CC × sequential / parallel model requests) |
| `generate-project.sh` | generates a synthetic multi-module JVM + KMP project that consumes the Kotlin Gradle plugin from `mavenLocal()` |
| `run-profiler.sh` | assembles the profiler classpath (profiler `lib/*` + integration test classes + `kotlin-import-models` jar from `~/.m2`) and runs `org.gradle.profiler.Main` |

## Running

```bash
# in the Kotlin repository
./gradlew install :kotlin-gradle-plugin-integration-tests:testClasses          # KGP + kotlin-import-models -> ~/.m2, build action classes
brew install gradle-profiler                                                    # or any distribution with a lib/ directory

P=libraries/tools/kotlin-gradle-plugin-integration-tests/src/test/resources/import-models-profiler
$P/generate-project.sh build/import-models-profiler/project 20 10               # 20 JVM + 10 KMP modules
$P/run-profiler.sh build/import-models-profiler/project                          # default-scenarios, --warmups 3 --iterations 10
$P/run-profiler.sh build/import-models-profiler/project --warmups 2 --iterations 5 \
    cold_in_process_ip_parallel cold_task_backed_ip_parallel                     # selected scenarios / other settings
```

`run-profiler.sh` passes everything after the project directory to gradle-profiler; the defaults it adds
(`--benchmark --warmups 3 --iterations 10 --gradle-version 9.7.0 --scenario-file ... --output-dir <project>/../profiler-output`)
are only used when the corresponding argument is absent. Results: `benchmark.csv` / `benchmark.html`, the build output of
every invocation is in `profile.log` (look for `Reusing configuration cache.`, `UP-TO-DATE`, and the
`Kotlin import models (...): N projects, M compilation units, K models` line printed by the action).

Add `--profile async-profiler` / `--profile jfr` instead of `--benchmark` to see where the time goes.

## Results (2026-09-17)

Gradle 9.7.0, synthetic project from `generate-project.sh 20 10`: 30 projects, 90 compilation units, 540 models per
sync. Apple Silicon laptop, warm daemon, `--warmups 2 --iterations 5`, median of the measured builds in ms:

| scenario | in-process | task-backed | notes |
|---|---:|---:|---|
| CC + IP, no change | **57** | 82 | both reuse the CC entry; `CONFIGURE SUCCESSFUL in 34ms`, no project is configured in either case |
| CC + IP, no change, parallel requests | **47** | 71 | same, models requested through `BuildController.run` |
| CC + IP, source change (`Jvm1.kt`) | **44** | 79 | CC entry stays valid, same as "no change" |
| no CC / no IP, no change | 625 | 518 | Gradle does not use the CC for model-building invocations without IP; the task-backed build still configures all 30 projects, only the model computation is skipped (tasks `UP-TO-DATE`) |
| no CC / no IP, no change, parallel requests | 485 | - | parallel model requests alone recover most of the difference |
| CC + IP, cold CC | 421 | 350 | full configuration + CC store in both cases |
| CC + IP, cold CC, parallel requests | **257** | 342 | |
| CC + IP, build script change (`jvm-1/build.gradle.kts`) | 551 | 460 | CC invalidated; task-backed executes 120 tasks after reconfiguring |
| first build on a cold daemon (any scenario) | ~5300-6800 | ~5300-6800 | dominated by daemon start-up / class loading, not by model building |

### What the numbers say

1. **With Isolated Projects, Gradle 9.7 already caches the tooling models.** In the "CC + IP, no change" scenarios the
   in-process variant serves all 540 models in ~50 ms without configuring a single project. The task-backed variant
   cannot beat that: it pays for restoring and executing the 120-task graph on top (~25-35 ms here). This contradicts the
   assumption behind the POC ("model building invocations are not cached") for the IP-enabled case.
2. **Without Isolated Projects the configuration cache is not used for model-building invocations at all**, regardless of
   `--configuration-cache`. The task-backed variant does not change that (the model request still forces a full
   configuration); it only saves the model computation itself, ~100 ms of ~600 ms on this project (~17%).
3. **The sequential-vs-parallel difference is bigger than the in-process-vs-task-backed difference** whenever the
   projects have to be configured (cold CC: 421 → 257 ms in-process). The gain of the task-backed variant in the
   sequential cold/script-change scenarios comes largely from Gradle executing the tasks in parallel, not from caching.
4. On this synthetic project the whole warm sync is well under a second; the model computation of KGP is cheap compared
   to configuration. A real-world project with slow configuration would widen the "no IP" gap in absolute terms, but not
   change the picture for the IP case.

### Caveats

* `KotlinImportModelsAllProjectsParallelBuildAction` requests a build-scoped model (`GradleProject`) before the parallel
  per-project requests: submitting the nested actions on an unconfigured build deadlocks Gradle 9.7 (the nested actions
  hold all build operation threads while waiting for the configuration lock, and the lock owner waits for free threads to
  configure the projects in parallel). IDEA does the same, so this only matters for this action.
* `--isolated-projects` needs Gradle 9.7+; for older versions replace it with `-Dorg.gradle.unsafe.isolated-projects=true`
  in the scenario file.
* The POC tasks are invalidated by the configuration cache as a whole (the model JSON is a task input computed at
  CC-store time), so "source change" and "no change" behave identically for both variants.

## Same thing without gradle-profiler

`KotlinImportModelsTaskBackedIT` runs an equivalent scenario (in-process → tasks with CC store → task-backed sync → tasks
with CC reuse → task-backed sync) and prints per-step wall-clock times and the number of build script evaluations.
