/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.testbase.GradleTest
import org.jetbrains.kotlin.gradle.testbase.JvmGradlePluginTests
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.assertExpectedImportModelsPresentInDump
import org.jetbrains.kotlin.gradle.testbase.assertHasDiagnostic
import org.jetbrains.kotlin.gradle.testbase.assertTasksExecuted
import org.jetbrains.kotlin.gradle.testbase.build
import org.jetbrains.kotlin.gradle.testbase.disableDefaultStdlibDependency
import org.jetbrains.kotlin.gradle.testbase.generateImportModelsSources
import org.jetbrains.kotlin.gradle.testbase.project
import org.jetbrains.kotlin.gradle.plugin.importmodel.importModelRequestFileKey
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModelKt.parameters
import org.jetbrains.kotlin.importmodels.proto.Result
import org.jetbrains.kotlin.importmodels.proto.SourceRoot
import org.jetbrains.kotlin.importmodels.proto.compilationUnitId
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import java.nio.file.Files
import kotlin.io.path.readBytes
import kotlin.io.path.writeText
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private const val DUMP_TASK = "dumpKotlinImportModels"
private const val DUMP_TASK_ARGUMENT = "-Pkotlin.internal.dumpKotlinImportModels=true"

// The dump names the per-unit files by the request key, so the test derives the same key
private fun requestFileKey(modelId: String, compilationName: String): String =
    importModelRequestFileKey(
        modelId,
        parameters { compilationUnitId = compilationUnitId { value = ":|jvm|$compilationName" } }.toByteArray(),
    )

@JvmGradlePluginTests
@MustRunOnChangesInGradle
class KotlinImportModelsDumpIT : KGPBaseTest() {
    @GradleTest
    fun `dump writes golden-comparable models without compiling`(gradleVersion: GradleVersion) {
        // The CRI flag defaults to !isCiBuild(), so the dump pins it to keep the goldens stable
        project(
            projectName = "simpleProject",
            gradleVersion = gradleVersion,
            buildOptions = defaultBuildOptions.copy(generateCompilerRefIndex = false),
        ) {
            disableDefaultStdlibDependency()
            build(DUMP_TASK, DUMP_TASK_ARGUMENT) {
                assertTasksExecuted(":$DUMP_TASK")
                // The dump needs nothing else built
                assertEquals(setOf(":$DUMP_TASK"), tasks.map { it.path }.toSet())
                assertHasDiagnostic(
                    KotlinToolingDiagnostics.InternalKotlinGradlePluginPropertiesUsed,
                    "kotlin.internal.dumpKotlinImportModels",
                )
            }

            val dumpRoot = projectPath.resolve("build/kotlin/import-models")
            assertExpectedImportModelsPresentInDump(projectPath, "simpleProject")
            val baseBytes = dumpRoot.resolve("base.bin").readBytes()

            val staleFile = dumpRoot.resolve("unexpected.txt")
            staleFile.writeText("stale")
            build(DUMP_TASK, DUMP_TASK_ARGUMENT) { assertTasksExecuted(":$DUMP_TASK") }
            assertFalse(Files.exists(staleFile))
            assertContentEquals(baseBytes, dumpRoot.resolve("base.bin").readBytes())
        }
    }

    @GradleTest
    fun `dump covers generated sources and test fixtures`(gradleVersion: GradleVersion) {
        project(projectName = "importModelsJvmProject", gradleVersion = gradleVersion) {
            disableDefaultStdlibDependency()
            generateImportModelsSources()
            build(DUMP_TASK, DUMP_TASK_ARGUMENT) {
                // The dump needs nothing else built, the generator included
                assertEquals(setOf(":$DUMP_TASK"), tasks.map { it.path }.toSet())
            }

            assertExpectedImportModelsPresentInDump(projectPath, "importModelsJvmProject")

            val dumpRoot = projectPath.resolve("build/kotlin/import-models")
            fun compilationUnitOf(compilationName: String): CompilationUnitModel =
                dumpRoot.resolve("${requestFileKey("compilationUnit", compilationName)}.bin").readBytes()
                    .let(Result::parseFrom).model.unpack(CompilationUnitModel::class.java)

            // The test-fixtures compilation serves its purpose, and the CRI output arrives
            // beside the classes one
            assertEquals(CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST_FIXTURES, compilationUnitOf("testFixtures").purpose)
            val mainUnit = compilationUnitOf("main")
            assertEquals(
                listOf(CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES, CompilationUnitModel.Output.Kind.OUTPUT_KIND_CRI),
                mainUnit.outputsList.sortedBy { it.path }.map { it.kind },
            )

            val generatedRoot = mainUnit.sourceRootsList.single { it.kind == SourceRoot.Kind.SOURCE_ROOT_KIND_GENERATED }
            assertEquals("build/generated/kotlin", generatedRoot.path)
        }
    }
}
