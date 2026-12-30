/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.Project
import org.gradle.api.file.SourceDirectorySet
import org.gradle.api.plugins.jvm.JvmTestSuite
import org.gradle.testing.base.TestingExtension
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.DATA_PATH
import org.jetbrains.kotlin.gradle.dsl.kotlinExtensionOrNull
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinWithJavaCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.isMain
import org.jetbrains.kotlin.gradle.plugin.mpp.isTest
import org.jetbrains.kotlin.gradle.plugin.mpp.isTestFixtures
import org.jetbrains.kotlin.gradle.targets.jvm.JAVA_TEST_FIXTURES_PLUGIN_ID
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.Action
import org.jetbrains.kotlin.importmodels.proto.ActionKt.gradleTask
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModelKt.output
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModelKt.parameters
import org.jetbrains.kotlin.importmodels.proto.SourceRoot
import org.jetbrains.kotlin.importmodels.proto.action
import org.jetbrains.kotlin.importmodels.proto.compilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.sourceRoot
import java.io.File
import java.nio.file.Path

internal fun Project.compilationUnitImportModel(
    parameters: CompilationUnitModel.Parameters,
    unit: ImportModelUnit,
): CompilationUnitModel {
    val compileTask = unit.compilation.compileTaskProvider.get() as KotlinCompile
    val targetView = unit.compilation.target.toImportModelTarget()
    return compilationUnitModel {
        id = KotlinImportModelIds.COMPILATION_UNIT
        this.parameters = parameters
        name = unit.compilation.name
        platform = targetView.platform
        targetName = targetView.key
        purpose = unit.compilation.importModelPurpose(this@compilationUnitImportModel)
        sourceRoots += unit.compilation.importModelSourceRoots(this@compilationUnitImportModel)
        outputs += importModelOutputs(this@compilationUnitImportModel, compileTask)
        compileTask.kotlinCompilerVersion.orNull?.let { compilerVersion = it.toImportModelVersion() }
    }
}

internal fun compilationUnitRequestParameters(unit: ImportModelUnit): ByteArray =
    parameters { compilationUnitId = unit.id }.toByteArray()

private fun KotlinCompilation<*>.importModelPurpose(project: Project): CompilationUnitModel.Purpose = when {
    isMain() -> CompilationUnitModel.Purpose.COMPILATION_PURPOSE_MAIN
    isTest() -> CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST
    isJvmTestSuite(project) -> CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST
    project.plugins.hasPlugin(JAVA_TEST_FIXTURES_PLUGIN_ID) && isTestFixtures() ->
        CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST_FIXTURES
    else -> CompilationUnitModel.Purpose.COMPILATION_PURPOSE_UNSPECIFIED
}

private fun Path.overlaps(other: Path): Boolean = startsWith(other) || other.startsWith(this)

private val KotlinCompilation<*>.importModelJavaRootDirs: Set<File>
    get() = (this as? KotlinWithJavaCompilation<*, *>)?.javaSourceSet?.java?.srcDirs.orEmpty()

private val KotlinSourceSet.importModelKotlinRootDirs: Set<File>
    get() = kotlin.srcDirs + generatedKotlin.srcDirs

private fun KotlinCompilation<*>.isJvmTestSuite(project: Project): Boolean {
    val sourceRoots = (defaultSourceSet.importModelKotlinRootDirs + importModelJavaRootDirs)
        .map(File::toPath).toSet()
    return project.extensions.findByType(TestingExtension::class.java)
        ?.suites?.withType(JvmTestSuite::class.java)
        ?.any { suite ->
            val suiteKotlinSourceSet = project.kotlinExtensionOrNull?.sourceSets?.findByName(suite.sources.name)
            val suiteRoots = (suite.sources.java.srcDirs + suiteKotlinSourceSet?.importModelKotlinRootDirs.orEmpty())
                .map(File::toPath)
            suiteRoots.any { root -> sourceRoots.any { it.overlaps(root) } }
        } == true
}

private fun KotlinCompilation<*>.importModelSourceRoots(project: Project): List<SourceRoot> {
    val javaRootPaths = importModelJavaRootDirs.map(File::toPath).toSet()

    fun SourceDirectorySet.rootsAs(
        kind: SourceRoot.Kind,
        checkIfRootContainsOnlyKotlinSources: Boolean,
    ): List<SourceRoot> {
        val rootPaths = srcDirs.map(File::toPath)
        if (rootPaths.isEmpty()) return emptyList()

        val outputPathsByBuilder = project.producingTasksOf(buildDependencies).orEmpty()
            .filter { it.project == project }
            .associateWith { task -> task.outputs.files.map { it.toPath() } }

        return rootPaths.map { path ->
            sourceRoot {
                this.path = project.importModelRelativePath(path)
                this.kind = kind
                if (checkIfRootContainsOnlyKotlinSources) {
                    isPureKotlin = javaRootPaths.none { javaRoot -> path.overlaps(javaRoot) }
                }
                producingActions += outputPathsByBuilder
                    .filterValues { outputPaths -> outputPaths.any { it.overlaps(path) } }
                    .keys.map { task -> gradleAction(task.path) }
            }
        }
    }

    val sourceSet = defaultSourceSet
    return buildList {
        addAll(sourceSet.kotlin.rootsAs(SourceRoot.Kind.SOURCE_ROOT_KIND_SOURCE, checkIfRootContainsOnlyKotlinSources = true))
        addAll(sourceSet.generatedKotlin.rootsAs(SourceRoot.Kind.SOURCE_ROOT_KIND_GENERATED, checkIfRootContainsOnlyKotlinSources = true))
        addAll(sourceSet.resources.rootsAs(SourceRoot.Kind.SOURCE_ROOT_KIND_RESOURCE, checkIfRootContainsOnlyKotlinSources = false))
    }
        .groupBy(SourceRoot::getPath)
        .map { (_, rootsAtPath) ->
            rootsAtPath.minBy { it.kind.dedupPriority }.toBuilder()
                .clearProducingActions()
                .addAllProducingActions(
                    rootsAtPath.flatMap { it.producingActionsList }.distinct().sortedBy { it.gradleAction.taskPath }
                )
                .build()
        }
        .sortedBy(SourceRoot::getPath)
}

private val SourceRoot.Kind.dedupPriority: Int
    get() = when (this) {
        SourceRoot.Kind.SOURCE_ROOT_KIND_GENERATED -> 0
        SourceRoot.Kind.SOURCE_ROOT_KIND_SOURCE -> 1
        SourceRoot.Kind.SOURCE_ROOT_KIND_RESOURCE -> 2
        else -> 3
    }

private fun importModelOutputs(
    project: Project,
    compileTask: KotlinCompile,
): List<CompilationUnitModel.Output> {
    val outputs = buildList {
        add(compileTask.destinationDirectory.get().asFile.toPath() to CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES)
        // Only the incremental compiler writes the CRI directory into the task's cacheable output
        if (
            compileTask.runViaBuildToolsApi.getOrElse(false) &&
            compileTask.generateCompilerRefIndex.getOrElse(false) &&
            compileTask.isIncrementalCompilationEnabled()
        ) {
            add(
                compileTask.taskBuildCacheableOutputDirectory.get().dir(DATA_PATH).asFile.toPath()
                        to CompilationUnitModel.Output.Kind.OUTPUT_KIND_CRI
            )
        }
    }
    val producingAction = gradleAction(compileTask.path)
    return outputs
        .map { (path, kind) ->
            output {
                this.path = project.importModelRelativePath(path)
                this.kind = kind
                producingActions += producingAction
            }
        }
        .sortedWith(compareBy(CompilationUnitModel.Output::getPath, CompilationUnitModel.Output::getKind))
}

private fun gradleAction(taskPath: String): Action = action {
    gradleAction = gradleTask { this.taskPath = taskPath }
}
