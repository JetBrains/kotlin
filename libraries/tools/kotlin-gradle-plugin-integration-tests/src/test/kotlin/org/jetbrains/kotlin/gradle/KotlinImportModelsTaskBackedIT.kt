/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.tooling.events.ProgressEvent
import org.gradle.tooling.events.task.TaskFinishEvent
import org.gradle.tooling.events.task.TaskSuccessResult
import org.gradle.util.GradleVersion
import org.gradle.kotlin.dsl.kotlin
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.uklibs.include
import org.jetbrains.kotlin.importmodels.proto.Error
import org.jetbrains.kotlin.importmodels.proto.Result
import java.io.File
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * POC: import models served from `generateKotlinImportModels` task outputs (`-Pkotlin.importModels.taskBacked=true`)
 * must be identical to the in-process models, and the model computation must be skipped entirely
 * when the generating tasks are executed with a configuration cache hit.
 */
class KotlinImportModelsTaskBackedIT : KGPBaseTest() {
    private val configurationCacheOptions
        get() = defaultBuildOptions.copy(
            configurationCache = BuildOptions.ConfigurationCacheValue.ENABLED,
            isolatedProjects = BuildOptions.IsolatedProjectsMode.ENABLED,
            runViaBuildToolsApi = true,
            generateCompilerRefIndex = true,
        )

    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.G_9_0)
    @JvmGradlePluginTests
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    fun `task-backed JVM import models match in-process models and are reused on repeated sync`(gradleVersion: GradleVersion) {
        project(
            projectName = "simpleProject",
            gradleVersion = gradleVersion,
            buildOptions = configurationCacheOptions,
        ) {
            buildScriptInjection {
                kotlinJvm.compilerOptions {
                    optIn.add("my.custom.OptInAnnotation")
                    freeCompilerArgs.add("-Xdebug")
                }
                val generateImportModelSources = project.tasks.register("generateImportModelSources") {
                    it.outputs.dir(project.layout.buildDirectory.dir("generated/import-models"))
                    it.doLast { error("generated-source producer must not execute during import-model retrieval") }
                }
                kotlinJvm.sourceSets.getByName("main").generatedKotlin.srcDir(generateImportModelSources)
                project.tasks.matching { it.name in setOf("run", "test", "compileKotlin", "compileTestKotlin") }.configureEach { task ->
                    task.doFirst { error("import-model retrieval must not execute ${task.path}") }
                }
                File(project.projectDir, CONFIGURATION_LOG).appendText("configured\n")
            }

            val generatingTasks = runTaskBackedScenario()

            assertEquals(
                setOf(
                    ":generateKotlinImportProjectModels",
                    ":generateKotlinImportModelJvmMain",
                    ":generateKotlinImportModelJvmTest",
                ),
                generatingTasks,
            )
            assertTrue(projectPath.resolve("build/kotlin/import-models/project/base.pb").exists())
            assertTrue(projectPath.resolve("build/kotlin/import-models/project/project.pb").exists())
            assertFalse(projectPath.resolve("build/classes/kotlin/main").exists())
            assertFalse(projectPath.resolve("build/generated/import-models").exists())
        }
    }

    @GradleTest
    @GradleTestVersions(minVersion = TestVersions.Gradle.G_9_0)
    @MppGradlePluginTests
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    fun `task-backed KMP import models match in-process models and are reused on repeated sync`(gradleVersion: GradleVersion) {
        val producer = project("empty", gradleVersion) {
            plugins {
                kotlin("multiplatform")
            }
            buildScriptInjection {
                kotlinMultiplatform.jvm("producerJvm")
                kotlinMultiplatform.linuxX64("producerLinuxX64")
            }
        }
        project(
            projectName = "empty",
            gradleVersion = gradleVersion,
            buildOptions = configurationCacheOptions,
        ) {
            plugins {
                kotlin("multiplatform")
            }
            include(producer, "producer")
            buildScriptInjection {
                kotlinMultiplatform.jvm {
                    mainRun {
                        mainClass.set("sample.MainKt")
                    }
                }
                kotlinMultiplatform.linuxX64()
                kotlinMultiplatform.sourceSets.getByName("commonMain").dependencies {
                    implementation(project(":producer"))
                }
                project.tasks.matching {
                    it.name in setOf("jvmRun", "jvmTest", "compileKotlinJvm", "compileTestKotlinJvm", "compileKotlinLinuxX64")
                }.configureEach { task ->
                    task.doFirst { error("import-model retrieval must not execute ${task.path}") }
                }
                File(project.projectDir, CONFIGURATION_LOG).appendText("configured\n")
            }

            val generatingTasks = runTaskBackedScenario()

            assertEquals(
                setOf(
                    ":generateKotlinImportProjectModels",
                    ":generateKotlinImportModelJvmMain",
                    ":generateKotlinImportModelJvmTest",
                    ":generateKotlinImportModelLinuxX64Main",
                    ":generateKotlinImportModelLinuxX64Test",
                    ":generateKotlinImportModelMetadataCommonMain",
                ),
                generatingTasks,
            )
            assertFalse(producer.projectPath.resolve("build/classes").exists())
        }
    }

    private class Sync(
        val models: KotlinImportModelsModels,
        val taskEvents: List<TaskFinishEvent>,
    ) {
        val taskPaths: Set<String> get() = taskEvents.map { it.descriptor.taskPath }.toSet()

        fun outcomes(): Map<String, String> = taskEvents.associate { event ->
            event.descriptor.taskPath to when (val result = event.result) {
                is TaskSuccessResult -> when {
                    result.isFromCache -> "FROM-CACHE"
                    result.isUpToDate -> "UP-TO-DATE"
                    else -> "EXECUTED"
                }
                else -> result.javaClass.simpleName
            }
        }
    }

    /**
     * The scenario mimics an IDE sync split into "run the generating tasks" and "read the models":
     *
     * 1. In-process baseline (current `KotlinModelBuilder` behaviour): a build action without tasks.
     * 2. `generateKotlinImportModels` as a regular build: configures the project, stores the configuration cache, executes tasks.
     * 3. Task-backed build action: the model builder only reads the `.pb` outputs, the models must be identical to the baseline.
     * 4. `generateKotlinImportModels` again: configuration cache hit, so the project is NOT configured and the models are NOT
     *    recomputed at all (the inputs are restored from the cache), tasks are `UP-TO-DATE`.
     * 5. Task-backed build action again: identical models.
     * 6. Root project outputs deleted: the task-backed builder must return errors instead of silently recomputing anything.
     * 7. Single-invocation variant (`BuildActionExecuter.forTasks`): tasks and models in one Tooling API call.
     *
     * @return paths of the root project tasks that generate the models (the lifecycle task excluded)
     */
    private fun TestProject.runTaskBackedScenario(): Set<String> {
        val taskBackedOptions = buildOptions.copy(freeArgs = buildOptions.freeArgs + "-P$TASK_BACKED_PROPERTY=true")
        val steps = Steps(projectPath.resolve(CONFIGURATION_LOG))

        val inProcess = steps.measure("in-process sync") { sync() }.result
        assertEquals(emptySet(), inProcess.taskPaths - ":help", "In-process model retrieval must not execute tasks")
        assertTrue(inProcess.models.all().all { it.hasModel() }, "In-process models must not contain errors")

        lateinit var generatingTasks: Set<String>
        val firstGeneration = steps.measure("generating tasks (CC stored)") {
            build(GENERATE_ALL_TASK, buildOptions = taskBackedOptions) {
                assertConfigurationCacheStored()
                generatingTasks = tasks.map { it.path }.filter { it != ":$GENERATE_ALL_TASK" }.toSet()
                assertTrue(generatingTasks.isNotEmpty())
                assertTrue(
                    generatingTasks.all { it.substringAfterLast(':').startsWith("generateKotlinImport") },
                    "Unexpected tasks: $generatingTasks",
                )
                assertTasksExecuted(generatingTasks)
            }
        }
        assertEquals(1, firstGeneration.configurations, "First generation must configure the project")

        val firstTaskBacked = steps.measure("task-backed sync (reads outputs)") { sync(buildOptions = taskBackedOptions) }.result
        assertEquals(inProcess.models, firstTaskBacked.models, "Task-backed models must be identical to in-process models")
        assertEquals(emptySet(), firstTaskBacked.taskPaths - ":help", "Task-backed model retrieval must not execute tasks")

        val secondGeneration = steps.measure("generating tasks (CC reused)") {
            build(GENERATE_ALL_TASK, buildOptions = taskBackedOptions) {
                assertConfigurationCacheReused()
                assertTasksUpToDate(generatingTasks)
            }
        }
        assertEquals(
            0,
            secondGeneration.configurations,
            "Second generation must not configure the project (and therefore must not recompute the import models)",
        )

        val secondTaskBacked = steps.measure("task-backed sync (reads outputs)") { sync(buildOptions = taskBackedOptions) }.result
        assertEquals(firstTaskBacked.models, secondTaskBacked.models, "Repeated task-backed sync must return identical models")

        projectPath.resolve("build/kotlin/import-models").toFile().deleteRecursively()
        val withoutOutputs = steps.measure("task-backed sync, outputs deleted") { sync(buildOptions = taskBackedOptions) }.result
        assertTrue(
            withoutOutputs.models.all().all { it.hasError() && it.error.errorType == Error.Type.ERROR_TYPE_UNSUPPORTED_MODEL_PARAMS },
            "Task-backed model builder must not compute models when the task outputs are missing",
        )

        val rootGeneratingTasks = generatingTasks.filter { it.lastIndexOf(':') == 0 }.toSet()
        val singleInvocation = steps.measure("task-backed sync + tasks (single call)") {
            sync(GENERATE_ALL_TASK, buildOptions = taskBackedOptions)
        }.result
        assertEquals(inProcess.models, singleInvocation.models, "Single-invocation task-backed models must be identical to in-process models")
        assertEquals(rootGeneratingTasks.associateWith { "EXECUTED" }, singleInvocation.outcomes().filterKeys { it in rootGeneratingTasks })

        println("POC import models (${gradleVersion.version}):\n${steps.report()}")
        return rootGeneratingTasks
    }

    private class Step<T>(val name: String, val result: T, val durationMillis: Long, val configurations: Int)

    /** Records wall-clock time and how many times the root project build script was evaluated for every step. */
    private class Steps(private val configurationLog: Path) {
        private val steps = mutableListOf<Step<*>>()

        private fun configurations() = if (configurationLog.exists()) configurationLog.readLines().size else 0

        inline fun <T> measure(name: String, action: () -> T): Step<T> {
            val configurationsBefore = configurations()
            val start = System.nanoTime()
            val result = action()
            return Step(name, result, (System.nanoTime() - start) / 1_000_000, configurations() - configurationsBefore).also { steps += it }
        }

        fun report(): String = steps.joinToString("\n") { step ->
            "  %-40s %6d ms, root project configured: %d".format(Locale.ROOT, step.name, step.durationMillis, step.configurations)
        }
    }

    private fun KotlinImportModelsModels.all(): List<Result> =
        listOf(base, project) + compilationUnits + compilerArguments + dependencies + compilerPluginDependencies + executions + runtimeDependencies

    private fun TestProject.sync(vararg tasks: String, buildOptions: BuildOptions = this.buildOptions): Sync {
        val taskEvents = mutableListOf<TaskFinishEvent>()
        val listener: (ProgressEvent) -> Unit = { event -> if (event is TaskFinishEvent) taskEvents += event }
        val result = runBuildAction(KotlinImportModelsBuildAction(), *tasks, buildOptions = buildOptions, progressListener = listener)
        return Sync(result.toModels(), taskEvents.toList())
    }

    private companion object {
        const val GENERATE_ALL_TASK = "generateKotlinImportModels"
        const val TASK_BACKED_PROPERTY = "kotlin.importModels.taskBacked"
        const val CONFIGURATION_LOG = "import-models-configurations.log"
    }
}
