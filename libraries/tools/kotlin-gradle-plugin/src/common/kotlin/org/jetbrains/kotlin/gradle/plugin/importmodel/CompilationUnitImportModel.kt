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
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinWithJavaCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.isMain
import org.jetbrains.kotlin.gradle.plugin.mpp.isTest
import org.jetbrains.kotlin.gradle.plugin.mpp.isTestFixtures
import org.jetbrains.kotlin.gradle.targets.jvm.JAVA_TEST_FIXTURES_PLUGIN_ID
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModelKt.output
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModelKt.parameters
import org.jetbrains.kotlin.importmodels.proto.SourceRoot
import org.jetbrains.kotlin.importmodels.proto.compilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.sourceRoot
import java.io.File

internal fun Project.compilationUnitImportModel(
    parameters: CompilationUnitModel.Parameters,
    unit: ImportModelUnit,
): CompilationUnitModel {
    val compileTask = unit.compilation.compileTaskProvider.get() as KotlinCompile
    return compilationUnitModel {
        id = KotlinImportModelIds.COMPILATION_UNIT
        this.parameters = parameters
        name = unit.compilation.name
        platform = unit.compilation.target.toImportModelTarget().platform
        // The plain JVM target's name is empty, so only a named target sets the field
        unit.compilation.target.targetName.takeIf { it.isNotEmpty() }?.let { targetName = it }
        purpose = unit.compilation.importModelPurpose(this@compilationUnitImportModel)
        sourceRoots += unit.compilation.importModelSourceRoots(this@compilationUnitImportModel)
        outputs += importModelOutputs(this@compilationUnitImportModel, compileTask)
        // The task carries the effective compiler version, the Build Tools API's when it substitutes one;
        // reading the property evaluates the build-tools classpath resolution KotlinCompileConfig wires,
        // so a failed resolution degrades to no version rather than failing the import
        val taskCompilerVersion = try {
            compileTask.kotlinCompilerVersion.orNull.also { version ->
                if (version == null) {
                    logger.debug("Task '{}' resolved no compiler version for its Kotlin compilation", compileTask.path)
                }
            }
        } catch (failure: Exception) { // Errors (OOM, StackOverflowError) propagate by design
            logger.debug("Failed to read the compiler version of the Kotlin compilation of task '{}'", compileTask.path, failure)
            null
        }
        taskCompilerVersion?.let { compilerVersion = it.toImportModelVersion() }
    }
}

/** The serialized parameters of the compilationUnit request for [unit]. */
internal fun compilationUnitRequestParameters(unit: ImportModelUnit): ByteArray =
    parameters { compilationUnitId = unit.id }.toByteArray()

// The purpose comes from the build's structure, never the compilation's name alone; an unknown
// compilation answers UNSPECIFIED, and consumers must not infer a purpose from the name
private fun KotlinCompilation<*>.importModelPurpose(project: Project): CompilationUnitModel.Purpose = when {
    isMain() -> CompilationUnitModel.Purpose.COMPILATION_PURPOSE_MAIN
    isTest() -> CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST
    isJvmTestSuite(project) -> CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST
    // The fixtures purpose belongs to the compilation the java-test-fixtures plugin creates
    isTestFixtures() && project.plugins.hasPlugin(JAVA_TEST_FIXTURES_PLUGIN_ID) ->
        CompilationUnitModel.Purpose.COMPILATION_PURPOSE_TEST_FIXTURES
    else -> CompilationUnitModel.Purpose.COMPILATION_PURPOSE_UNSPECIFIED
}

// A registered JVM test suite owns this compilation's name
private fun KotlinCompilation<*>.isJvmTestSuite(project: Project): Boolean =
    project.extensions.findByType(TestingExtension::class.java)
        ?.suites?.withType(JvmTestSuite::class.java)?.names?.contains(name) == true

private fun KotlinCompilation<*>.importModelSourceRoots(project: Project): List<SourceRoot> {
    // One Java source set per Kotlin/JVM compilation; absent on other targets this file does not serve
    val javaRootPaths = (this as? KotlinWithJavaCompilation<*, *>)
        ?.javaSourceSet?.java?.srcDirs?.map(File::toPath)?.toSet() ?: emptySet()

    fun SourceDirectorySet.rootsAs(kind: SourceRoot.Kind): List<SourceRoot> = srcDirs.map { dir ->
        val path = dir.toPath()
        sourceRoot {
            this.path = project.importModelRelativePath(path)
            this.kind = kind
            // A root whose tree meets the Java sources of the compilation is not pure Kotlin
            isPureKotlin = kind != SourceRoot.Kind.SOURCE_ROOT_KIND_RESOURCE &&
                    javaRootPaths.none { javaRoot -> path.startsWith(javaRoot) || javaRoot.startsWith(path) }
        }
    }

    // One source set per compilation: the JVM target's plain one; platform targets' shared source
    // sets arrive with the later tickets
    val sourceSet = defaultSourceSet
    return buildList {
        addAll(sourceSet.kotlin.rootsAs(SourceRoot.Kind.SOURCE_ROOT_KIND_SOURCE))
        addAll(sourceSet.generatedKotlin.rootsAs(SourceRoot.Kind.SOURCE_ROOT_KIND_GENERATED))
        addAll(sourceSet.resources.rootsAs(SourceRoot.Kind.SOURCE_ROOT_KIND_RESOURCE))
    }
        // A path several kinds share keeps one root, the generated kind first
        .groupBy(SourceRoot::getPath)
        .map { (_, rootsAtPath) -> rootsAtPath.minBy { it.kind.dedupPriority } }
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
        // Only the incremental compiler writes the CRI directory into the task's cacheable output, so
        // the output exists only with the Build Tools API, CRI and incremental compilation all enabled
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
    return outputs
        .map { (path, kind) ->
            output {
                this.path = project.importModelRelativePath(path)
                this.kind = kind
            }
        }
        .sortedWith(compareBy(CompilationUnitModel.Output::getPath, CompilationUnitModel.Output::getKind))
}
