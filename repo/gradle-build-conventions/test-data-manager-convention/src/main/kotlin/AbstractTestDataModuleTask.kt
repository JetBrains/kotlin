/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction
import org.gradle.process.CommandLineArgumentProvider
import java.io.File

/**
 * Base class for the `-P`-driven test data manager tasks: [CheckTestDataModuleTask] (`checkTestData`)
 * and [UpdateTestDataModuleTask] (`updateTestData`).
 *
 * Both tasks are [JavaExec] tasks that run the module's tests via `TestDataManagerRunner` with a
 * **fixed** mode. Their options are accepted **only** as Gradle properties (`-P`), never as `--option`
 * CLI flags.
 *
 * ## Why `-P` options instead of `@Option`
 *
 * Only values **consumed during the configuration phase** are part of Gradle's configuration-cache
 * (CC) key. `@Option` CLI flags are applied while the task is *configured*, so iterating on, e.g.,
 * `--test-data-path` via `--option` re-runs configuration (1–2 minutes on this project) for each
 * distinct value. The options here are instead declared as `@Input` properties fed from `-P` Gradle
 * properties (see the plugin's `wireOptions`), resolved **lazily at execution time**. A lazily
 * resolved provider is not a configuration input, so the CC entry stays stable across option values
 * and subsequent invocations skip reconfiguration; on CC reuse the provider is re-evaluated, so the
 * current `-P` value takes effect rather than a stale cached one.
 *
 * ## Trade-off: never UP-TO-DATE, not build-cacheable
 *
 * The options are tracked `@Input`s, but these tasks declare **no outputs**. Gradle needs declared
 * outputs both for UP-TO-DATE checks and for the build cache, so the tasks always re-run: the runner
 * is invoked on every invocation regardless of input values. This is intentional — they are
 * [JavaExec] tasks that always execute their tests anyway. Making them cacheable would require
 * modeling the managed test data files as task outputs, which is out of scope here.
 *
 * ## Options
 *
 * All options are passed as Gradle properties; they are forwarded to the test runner as `-D<key>`
 * system properties at execution time.
 *
 * | Property                                                        | Effect                                                            |
 * |-----------------------------------------------------------------|-------------------------------------------------------------------|
 * | `org.jetbrains.kotlin.testDataManager.options.testDataPath`     | Comma-separated repository-relative test data paths (dir or file) |
 * | `org.jetbrains.kotlin.testDataManager.options.testClassPattern` | Regex pattern for test class names                                |
 * | `org.jetbrains.kotlin.testDataManager.options.goldenOnly`       | Run only golden tests (empty variant chain)                       |
 * | `org.jetbrains.kotlin.testDataManager.options.incremental`      | Only run variant tests for changed golden paths                   |
 * | `org.jetbrains.kotlin.testDataManager.options.runId`            | Id of the run, names the report (generated if not set)            |
 * | `org.jetbrains.kotlin.testDataManager.options.rerunId`          | Id of the run to rerun: without `testDataPath`, its failed tests  |
 * | `org.jetbrains.kotlin.testDataManager.options.output`           | `verbose` prints every group, pass and timing                     |
 *
 * @see CheckTestDataModuleTask
 * @see UpdateTestDataModuleTask
 */
abstract class AbstractTestDataModuleTask : JavaExec() {
    /**
     * The fixed mode this task runs in; forwarded to the runner. Each concrete subclass pins it.
     *
     * `@Internal` because the mode is a constant of the task type, not a user-supplied input.
     */
    @get:Internal
    protected abstract val mode: Mode

    /** Comma-separated repository-relative test data paths (directory or file) to filter tests. */
    @get:[Input Optional]
    abstract val testDataPath: Property<String>

    /** Regex pattern for test class names. */
    @get:[Input Optional]
    abstract val testClassPattern: Property<String>

    /** When `true`, runs only golden tests (empty variant chain). */
    @get:[Input Optional]
    abstract val goldenOnly: Property<Boolean>

    /** When `true`, only runs variant tests for golden paths that changed (effective in update mode). */
    @get:[Input Optional]
    abstract val incremental: Property<Boolean>

    /**
     * The directories of the module's test classes, where the runner discovers the managed tests. `@Internal`: they are a part of the
     * [classpath], which is the input.
     */
    @get:Internal
    abstract val testClassesDirs: ConfigurableFileCollection

    /**
     * The regex for the names of the classes that the runner discovers as managed tests.
     * If it is not set, the runner discovers only the generated classes.
     * A setting of the module ([TestDataManagerExtension.candidateClassPattern]), not an option of a run.
     */
    @get:[Input Optional]
    abstract val candidateClassPattern: Property<String>

    /**
     * Id of the run, the name of the report `build/test-data-manager/<runId>.json`. A caller running several modules
     * passes one id to all of them; without it, the runner generates a UUIDv7 at execution time.
     */
    @get:[Input Optional]
    abstract val runId: Property<String>

    /**
     * Id of the earlier run this one reruns: its report survives the rotation of old reports. Without [testDataPath], the run
     * takes the test data paths of the tests that failed in that run in this module, with all their variants.
     */
    @get:[Input Optional]
    abstract val rerunId: Property<String>

    /** `verbose` prints the progress of every group and pass and the timings; the default output is compact. */
    @get:[Input Optional]
    abstract val output: Property<String>

    /**
     * Where the runner writes its reports. `@Internal`: declaring it as an output would let Gradle consider the task
     * UP-TO-DATE, while it has to run every time.
     */
    @get:Internal
    abstract val reportDirectory: DirectoryProperty

    /** Whether the task runs from IDEA, which reads the test events the runner prints, see [IjLogLineOutputStream]. */
    @get:Internal
    abstract val ideIntegration: Property<Boolean>

    /**
     * Environment variables inherited from the carrier `Test` task.
     *
     * [JavaExec] has no lazy environment API, so the value is captured here and applied in [exec].
     * `@Internal` like [JavaExec.getEnvironment].
     */
    @get:Internal
    abstract val inheritedEnvironment: MapProperty<String, String>

    /**
     * JVM argument providers inherited from the carrier `Test` task.
     *
     * [JavaExec.getJvmArgumentProviders] is a plain list with no lazy API, so the providers are captured here
     * and added in [exec].
     */
    @get:Nested
    abstract val inheritedJvmArgumentProviders: ListProperty<CommandLineArgumentProvider>

    init {
        group = "verification"
        mainClass.set("org.jetbrains.kotlin.analysis.test.data.manager.TestDataManagerRunner")
    }

    /**
     * Applies the inherited options that have no lazy [JavaExec] counterpart, forwards the fixed [mode] and
     * every set option to the test runner as `-D` system properties, then delegates to [JavaExec.exec].
     *
     * All options are forwarded regardless of [mode] for symmetry; the runner ignores options that are
     * irrelevant to the current mode (e.g. `incremental` is effective only in update mode).
     */
    @TaskAction
    override fun exec() {
        environment(inheritedEnvironment.get())
        jvmArgumentProviders.addAll(inheritedJvmArgumentProviders.get())
        systemProperty(TestDataManagerOption.MODE, mode)
        forwardOption(TestDataManagerOption.TEST_DATA_PATH, testDataPath)
        forwardOption(TestDataManagerOption.TEST_CLASS_PATTERN, testClassPattern)
        forwardOption(TestDataManagerOption.GOLDEN_ONLY, goldenOnly)
        forwardOption(TestDataManagerOption.INCREMENTAL, incremental)
        forwardOption(TestDataManagerOption.RUN_ID, runId)
        forwardOption(TestDataManagerOption.RERUN_ID, rerunId)
        forwardOption(TestDataManagerOption.OUTPUT, output)
        systemProperty(TestDataManagerOption.REPORT_DIR, reportDirectory.get().asFile.absolutePath)
        systemProperty(TestDataManagerOption.TEST_CLASSES_DIRS, testClassesDirs.files.joinToString(File.pathSeparator) { it.absolutePath })
        forwardOption(TestDataManagerOption.CANDIDATE_CLASS_PATTERN, candidateClassPattern)
        if (ideIntegration.getOrElse(false)) standardOutput = IjLogLineOutputStream(System.out)
        super.exec()
    }

    private fun forwardOption(key: String, value: Provider<*>) {
        value.orNull?.let { systemProperty(key, it) }
    }

    /**
     * How a test data manager task handles test data file mismatches:
     * - [CHECK] fails on mismatches without modifying anything.
     * - [UPDATE] rewrites mismatched files.
     *
     * The forwarded name is parsed by `TestDataManagerRunner` inside the test process.
     */
    protected enum class Mode {
        CHECK,
        UPDATE,
    }
}
