/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(DelicateTestFederationApi::class)

import org.gradle.api.internal.tasks.testing.junitplatform.JUnitPlatformTestFramework
import org.jetbrains.kotlin.testFederation.*

/**
 * Plugin for registering the `checkTestData` and `updateTestData` tasks in a module.
 *
 * Apply this plugin to modules that have managed test data.
 *
 * ## Tasks
 *
 * - **`checkTestData`** ([CheckTestDataModuleTask]) — runs tests and fails on mismatches without
 *   modifying anything.
 * - **`updateTestData`** ([UpdateTestDataModuleTask]) — runs tests and updates files on mismatches.
 *
 * Both accept their options only via `-P` Gradle properties (not `--option` CLI flags) — see
 * [AbstractTestDataModuleTask] for the rationale and the full option list.
 *
 * ## Usage
 *
 * ```bash
 * # Check mode
 * ./gradlew :analysis:analysis-api-fir:checkTestData \
 *     -Porg.jetbrains.kotlin.testDataManager.options.testDataPath=path/to/file.kt
 *
 * # Update mode
 * ./gradlew :analysis:analysis-api-fir:updateTestData \
 *     -Porg.jetbrains.kotlin.testDataManager.options.testDataPath=path/to/file.kt
 *
 * # Or across all modules with the plugin (Gradle task-name matching)
 * ./gradlew updateTestData -Porg.jetbrains.kotlin.testDataManager.options.testClassPattern=.*Fir.*
 * ```
 *
 * There is no global orchestrator task — each module reads its own `-P` properties independently.
 *
 * ## Ordering
 *
 * [TestDataManagerExtension.mustRunAfterProjects] orders the tasks, as well as `test`, across modules
 * (e.g., golden modules first):
 *
 * ```kotlin
 * testDataManager {
 *     mustRunAfterProjects.add(":analysis:analysis-api-fir")
 * }
 * ```
 *
 * ## Test packages
 *
 * [TestDataManagerExtension.testPackages] declares the packages of the module's managed tests outside `org.jetbrains.kotlin`,
 * the default:
 *
 * ```kotlin
 * testDataManager {
 *     testPackages.add("org.jetbrains.kotlinx.serialization")
 * }
 * ```
 */

val testDataManager = extensions.create<TestDataManagerExtension>("testDataManager")

tasks.named { it == "test" }.configureEach {
    mustRunAfter(testDataManager.mustRunAfterProjects.map { projectPaths -> projectPaths.map { "$it:test" } })
}

tasks.register<TestDataManagerModuleTask>(testDataManagerModuleTaskName) {
    projectPath.set(project.path)
    projectDirectory.set(project.projectDir.absolutePath)
    // Read when the task graph is stored in the configuration cache, after the module has declared its test data
    testData.set(
        project.provider { project.extensions.findByType<ProjectTestsExtension>() }
            .flatMap { it.declaredTestData }
            .map { directories -> directories.map { it.asFile.absolutePath } }
            .orElse(emptyList())
    )
    testInputsChecked.set(project.provider { project.pluginManager.hasPlugin("test-inputs-check") })
}

tasks.register<CheckTestDataModuleTask>(checkTestDataTaskName) {
    wireOptions(testDataManager)
}

tasks.register<UpdateTestDataModuleTask>(updateTestDataTaskName) {
    wireOptions(testDataManager)
}

/**
 * Wires a test-data manager-style [JavaExec] task to mirror the module's regular `test` task
 * so tests run the same way under the manager as they do normally.
 *
 * Shared by both [CheckTestDataModuleTask] and [UpdateTestDataModuleTask] registrations.
 */
private fun AbstractTestDataModuleTask.wireOptions(extension: TestDataManagerExtension) {
    /**
     * Wires each option's convention from its `-P` Gradle property. The providers are resolved lazily at
     * execution time, so they are not configuration-cache inputs — see [AbstractTestDataModuleTask].
     */
    testDataPath.convention(project.providers.gradleProperty(TestDataManagerOption.TEST_DATA_PATH))
    testClassPattern.convention(project.providers.gradleProperty(TestDataManagerOption.TEST_CLASS_PATTERN))
    goldenOnly.convention(project.providers.gradleProperty(TestDataManagerOption.GOLDEN_ONLY).map { it.toBoolean() })
    incremental.convention(project.providers.gradleProperty(TestDataManagerOption.INCREMENTAL).map { it.toBoolean() })
    runId.convention(project.providers.gradleProperty(TestDataManagerOption.RUN_ID))
    rerunId.convention(project.providers.gradleProperty(TestDataManagerOption.RERUN_ID))
    output.convention(project.providers.gradleProperty(TestDataManagerOption.OUTPUT))
    testPackages.convention(extension.testPackages)

    /**
     * The `Test` task configured exactly like the module's `test`, but never executed (see `createGeneralTestTask`).
     *
     * All options below are mapped lazily from it. With the configuration cache (on by default in this repository),
     * the mapped providers are evaluated once, when the cache entry is stored, i.e., after all configuration
     * of the carrier has been applied, so the `Test` instance is never read while this task executes.
     * Without the configuration cache, they are evaluated when first queried, right before execution.
     */
    val carrier = tasks.named<Test>(testDataManagerWarmupTaskName)

    // Runs everything the carrier depends on: compilation of the test classpath and all its other inputs.
    // The carrier itself is skipped by its `onlyIf`.
    dependsOn(carrier)

    // Orders same-named tasks across modules, e.g., `:moduleB:checkTestData` after `:moduleA:checkTestData`.
    // Resolved as plain task paths when the task graph is built.
    val peerTaskName = name
    mustRunAfter(extension.mustRunAfterProjects.map { projectPaths -> projectPaths.map { "$it:$peerTaskName" } })

    javaLauncher.set(carrier.flatMap { it.javaLauncher })
    workingDirectory.set(carrier.flatMap { it.workingDirectory })

    // Includes both compiled test classes AND dependencies.
    // `Test.classpath` is a plain `FileCollection` that may be replaced later, so a provider of it is used.
    classpath(carrier.map { it.classpath })

    // `JavaExec` parses `-ea`, `-Xms`, `-Xmx` and `-D` from `jvmArguments` back into the corresponding options
    // at execution time, so this is equivalent to copying them one by one, but lazy.
    jvmArguments.addAll(carrier.map { test ->
        buildList {
            addAll(test.jvmArgs)
            if (test.enableAssertions) add("-ea")
            test.minHeapSize?.let { add("-Xms$it") }
            test.maxHeapSize?.let { add("-Xmx$it") }

            /**
             * Filter out system properties used by `test-inputs-check`.
             * Otherwise, the task would crash with either missing security policy or `declared-inputs-for-test.txt` file.
             *
             * Also see KT-84278.
             */
            test.systemProperties
                .filterKeys { !it.startsWith("java.security.") && !it.startsWith("test.instrumenter.") }
                .forEach { (key, value) -> add(if (value == null) "-D$key" else "-D$key=$value") }
        }
    })

    inheritedEnvironment.set(carrier.map { test -> test.environment.mapValues { it.value.toString() } })

    /**
     * Filter out JVM argument provider used by `test-inputs-check`
     */
    inheritedJvmArgumentProviders.set(carrier.map { test ->
        test.jvmArgumentProviders.filter { it !is JfrArgumentProvider }
    })

    // IDE integration: mark the task the same way as `Test` so IDEA's test runner picks it up
    // and forwards `idea.active` to enable IDE integration in `TestDataManagerRunner`.
    if (project.providers.systemProperty("idea.active").isPresent) {
        extra["idea.internal.test"] = true
        systemProperty("idea.active", "true")
        ideIntegration.set(true)
    }

    // The test federation convention gives these to a `Test` task only in its `doFirst`, which the carrier never runs.
    // Without them, the test runtime rejects every test of a declared subset. The manager runs the tests without the
    // JUnit Platform options of the carrier, so the tags of `test` are applied only by the runtime, which then skips the
    // tests `test` excludes before checking their subsets. The system properties take precedence over the environment,
    // so a subset or tags requested there don't select tests: the manager runs all managed tests that `test` runs.
    systemProperty(TEST_FEDERATION_TASK_PATH_KEY, path)
    systemProperty(TEST_FEDERATION_SUBSETS_KEY, TestSubset.AllTests.name)
    jvmArguments.addAll(carrier.map { test ->
        val federation = test.testFederationExtension
        val junitPlatformOptions = (test.testFramework as? JUnitPlatformTestFramework)?.options
        listOf(
            "-D$TEST_FEDERATION_DOMAINS_KEY=${test.testFederationDomains.get().toArgumentString()}",
            "-D$TEST_FEDERATION_TASK_DECLARED_SUBSETS_KEY=${federation.allDeclaredSubsets.get().toArgumentString()}",
            "-D$TEST_FEDERATION_TASK_INCLUDE_TAGS_KEY=${junitPlatformOptions?.includeTags.orEmpty().joinToString(",")}",
            "-D$TEST_FEDERATION_TASK_EXCLUDE_TAGS_KEY=${junitPlatformOptions?.excludeTags.orEmpty().joinToString(",")}",
            "-D$TEST_FEDERATION_AUTO_SMOKE_TEST_PERCENTAGE_KEY=${federation.smokeTests.autoSamplePercentage.getOrElse(0)}",
        )
    })

    // Pass project name for unique test IDs when running multiple modules in parallel
    systemProperty(TestDataManagerOption.PROJECT_NAME, project.path)

    // `testDataPath` is relative to the root project directory, like `@TestMetadata` and the test data roots of
    // `ProjectTestsExtension`, while tests run in the module directory. The project directory lets the runner suggest
    // the repository-relative form of a module-relative path. `rootDir` is allowed with Isolated Projects.
    systemProperty(TestDataManagerOption.ROOT_DIR, project.rootDir.absolutePath)
    systemProperty(TestDataManagerOption.PROJECT_DIR, project.projectDir.absolutePath)

    // The machine-readable reports, `<runId>.json`, go into the module's own build directory
    reportDirectory.convention(project.layout.buildDirectory.dir("test-data-manager"))
}
