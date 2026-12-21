# Test Data Manager Convention Plugin

Gradle convention plugin for managing test data files in the Kotlin project.

## Overview

The test data manager provides automated checking and updating of test data files. It runs tests in a special mode that compares actual
output against expected files and can update them when differences are found.

## Plugin

### `test-data-manager`

Apply to modules that have managed test data, together with `test-inputs-check`, and declare the test data the tests read:

```kotlin
plugins {
    id("test-data-manager")
    id("test-inputs-check")
}

projectTests {
    testData(project.isolated, "testData")
}
```

The wrapper of the test data manager runs a module only for the paths in or around its declared test data, so the
declarations must be complete, which `test-inputs-check` ensures: it fails the tests on any other test data they read.

This registers three tasks in the module:

- **`checkTestData`** ([CheckTestDataModuleTask]) — runs tests and **fails** on mismatches without modifying anything. Use for verification
  (e.g., CI, or sanity-checking generated files).
- **`updateTestData`** ([UpdateTestDataModuleTask]) — runs tests and **updates** files on mismatches.
- **`testDataManagerModule`** ([TestDataManagerModuleTask]) — prints the project path, the directory and the declared test data of the
  module for the wrapper; it fails if the module doesn't apply `test-inputs-check`.

Both accept their options only via `-P` Gradle properties (not `--option` CLI flags); see
[Configuration Cache](#configuration-cache) for why. There is no global orchestrator task — Gradle's task-name matching runs the task in every
applicable module.

### Test discovery

The tasks discover the managed tests in the test classes directories where the module's `test` finds its tests, so a managed test
in any package is found.

A module whose managed tests run in a test task of their own makes the manager mirror that task instead of `test`; a project
mirrors at most one task:

```kotlin
projectTests {
    testTask(taskName = "testDumps", skipInLocalBuild = false, mirroredByTestDataManager = true) { ... }
}
```

Only the classes whose names end with `Generated` are candidates by default. A module can set another pattern for the names
of its candidate classes, e.g., a module whose managed tests are written by hand:

```kotlin
testDataManager {
    candidateClassPattern = ".*"
}
```

## Usage

### Per-Module Execution

Run on a single module:

```bash
# Check mode - fails if test data doesn't match, writes nothing
./gradlew :analysis:analysis-api-fir:checkTestData

# Update mode - updates test data files
./gradlew :analysis:analysis-api-fir:updateTestData

# Filter by test data path
./gradlew :analysis:analysis-api-fir:updateTestData \
    -Porg.jetbrains.kotlin.testDataManager.options.testDataPath=analysis/analysis-api/testData/myTest.kt

# Filter by test class pattern
./gradlew :analysis:analysis-api-fir:updateTestData \
    -Porg.jetbrains.kotlin.testDataManager.options.testClassPattern=.*Fir.*
```

### Across All Modules

Gradle's task-name matching runs the task in every module with the plugin:

```bash
# Check all test data
./gradlew checkTestData

# Update all test data
./gradlew updateTestData

# Filter by path or pattern (applies to all modules)
./gradlew updateTestData -Porg.jetbrains.kotlin.testDataManager.options.testDataPath=analysis/analysis-api/testData/myTest.kt

# Run only golden tests (skip variant-specific tests)
./gradlew updateTestData -Porg.jetbrains.kotlin.testDataManager.options.goldenOnly=true

# Incremental update — only run variant tests for changed golden paths
./gradlew updateTestData -Porg.jetbrains.kotlin.testDataManager.options.incremental=true
```

### Module Filtering

To limit the run to a subset of modules, supply explicit task paths:

```bash
# Single module
./gradlew :analysis:analysis-api-fir:updateTestData

# Multiple modules
./gradlew :analysis:analysis-api-fir:updateTestData :analysis:stubs:updateTestData
```

## Available Options

All options are passed as `-P` Gradle properties under the
`org.jetbrains.kotlin.testDataManager.options.*` namespace and forwarded to the test runner as `-D`
system properties at execution time.

| Gradle property                                                 | Effect                                                                     |
|-----------------------------------------------------------------|----------------------------------------------------------------------------|
| `org.jetbrains.kotlin.testDataManager.options.testDataPath`     | Comma-separated repository-relative test data paths (dir or file)          |
| `org.jetbrains.kotlin.testDataManager.options.testClassPattern` | Regex the fully qualified test class name must match in full (`.*Fir.*`)   |
| `org.jetbrains.kotlin.testDataManager.options.goldenOnly`       | Run only golden tests (empty variant chain)                                |
| `org.jetbrains.kotlin.testDataManager.options.incremental`      | Only run variant tests for changed golden paths (effective in update mode) |
| `org.jetbrains.kotlin.testDataManager.options.runId`            | Id of the run, names the report (a UUIDv7 is generated if not set)         |
| `org.jetbrains.kotlin.testDataManager.options.rerunId`          | Id of the run this one reruns: without `testDataPath`, its failed tests    |
| `org.jetbrains.kotlin.testDataManager.options.output`           | `verbose` prints every group, pass and the timings (default: compact)      |

`testDataPath` entries are relative to the repository root, as in `@TestMetadata`, or absolute paths inside the
repository. A path matches whole names only (`dir`, `dir/file.kt`, or `dir/file` without the extension), and a path that
does not exist fails the run instead of silently matching nothing. Only the candidate classes of the module (see
[Test discovery](#test-discovery)) implementing `ManagedTest` are managed. A module where nothing matches the filters passes,
since in a multi-module run most modules have nothing to run.

## Reports

Every run writes a machine-readable report into the module's build directory, `build/test-data-manager/<runId>.json`,
and prints its path as `Test data manager report: <path>`. With `-q`, the task output is only a few lines per module,
ending with that line. The report holds:

- `status`: `PASSED`, `FAILED` (test data problems or test errors) or `ERROR` (the run itself failed: an invalid
  `testDataPath`, variant chain conflicts, a crash of the runner; see `runErrors`);
- the test counts, including the tests skipped by `incremental`;
- `problems`: one entry per test data file that doesn't match, with its kind (`MISMATCH`, `MISSING_FILE`,
  `REDUNDANT_FILE`, `UNEXPECTED_FILE`), the file `updateTestData` would write or delete, the file the output was
  compared with, and in `actualFile` the actual output saved under `build/test-data-manager/<runId>/actual/`, ready for
  `diff`;
- `testErrors`: other failures with the exception class, message and the top of the stack trace;
- `recoveredTests`: tests that failed and then passed when the convergence loop re-ran them, with their earlier
  failures. They don't fail the run, but may be flaky;
- `fileActions`: the files the run created, updated or deleted. Only writes made through `ManagedTestAssertions` are
  listed; use `git status` for the complete picture.

Paths inside the repository are relative to its root, others are absolute. `runId` may contain letters, digits, `.`,
`_` and `-`; without it, each module generates its own UUIDv7, which sorts by time. Pass one `runId` to several modules
to find all their reports of one run. The 5 most recent reports of a module are
kept. Since `runId` is resolved lazily like the other options, changing it doesn't invalidate the configuration cache.

## Rerunning the Failed Tests

`rerunId` names an earlier run of the task. Without `testDataPath`, each module reruns the test data files of the tests
that failed in that run in this module, with a problem or a test error, with all their variants; a module where no test
failed then runs nothing and passes. The rerun is a run of its own, so pass it a new `runId`; the report of the run it
reruns survives the rotation. The other options apply as given.

```bash
./gradlew :analysis:analysis-api-fir:checkTestData -Porg.jetbrains.kotlin.testDataManager.options.runId=first
./gradlew :analysis:analysis-api-fir:updateTestData -Porg.jetbrains.kotlin.testDataManager.options.runId=second \
    -Porg.jetbrains.kotlin.testDataManager.options.rerunId=first
```

The failures a module can't rerun fail the run with run errors: it has no report of that run (the module didn't run then,
its run didn't finish, or the report was rotated), that run failed there with run errors, a test failed without a test
data path, or a failed test data file has no test the other options select anymore. With `testDataPath`, the run takes
these paths and only keeps the report of `rerunId`: that is how the wrapper's `--rerun` passes the paths of the failed
tests of all modules.

## Configuration Cache

With `--configuration-cache` enabled, two consecutive runs of the same task that differ only in the values of the `-P` options listed above
will reuse the same CC entry — Gradle prints
`Reusing configuration cache.` and skips reconfiguration entirely. Only values **consumed during the configuration phase** affect the CC
key. `@Option` CLI flags are applied while the task is configured, so iterating on `--test-data-path` via `--option` would force a full
reconfiguration (often 1–2 minutes) on every value change. The options here are `@Input` properties fed from `-P` Gradle properties and
resolved **lazily at execution time**, which is not a configuration input, so the CC entry stays stable across option values. On CC reuse
the provider is re-evaluated, so the current `-P` value takes effect rather than a stale cached one.

### Trade-off: never UP-TO-DATE, not build-cacheable

The options are tracked `@Input`s, but these tasks declare **no outputs**. Gradle needs declared outputs both for UP-TO-DATE checks and for
the build cache, so both tasks always re-run: the test runner is invoked on every invocation regardless of input values. This is intentional
— they are `JavaExec` tasks that always execute their tests anyway. Making them cacheable would require modeling the managed test data files
as task outputs, which is out of scope here.

## Execution Order

Module ordering is declared in `testDataManager { mustRunAfterProjects }`. This ensures that golden modules (which establish baseline `.txt`
files) run before dependent modules (which may create variants like `.descriptors.txt`).

To configure ordering, list the projects whose tasks must run first in `build.gradle.kts`:

```kotlin
testDataManager {
    mustRunAfterProjects.add(":analysis:analysis-api-fir")
}
```

`test`, `checkTestData` and `updateTestData` each run after the same task of these projects.

## See Also

- [analysis/test-data-manager](../../../analysis/test-data-manager/README.md) — Implementation module with `ManagedTest` interface and
  `assertEqualsToTestDataFile()` assertions
