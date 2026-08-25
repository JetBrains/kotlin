/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.gradle.plugin.KotlinProjectSetupAction
import org.jetbrains.kotlin.gradle.tasks.locateOrRegisterTask
import org.jetbrains.kotlin.importmodels.internal.KotlinImportModelSerialization
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.CompilerArgumentsModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt
import org.jetbrains.kotlin.importmodels.proto.ExecutionsModel
import java.nio.file.Path
import java.util.Locale
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText
import javax.inject.Inject

private const val DUMP_KOTLIN_IMPORT_MODELS_TASK_NAME = "dumpKotlinImportModels"

internal val KotlinImportModelsDumpTaskSetupAction = KotlinProjectSetupAction {
    locateOrRegisterKotlinImportModelsDumpTask()
}

internal fun Project.locateOrRegisterKotlinImportModelsDumpTask(): TaskProvider<KotlinImportModelsDumpTask> =
    locateOrRegisterTask(DUMP_KOTLIN_IMPORT_MODELS_TASK_NAME) { task ->
        task.group = "ide"
        task.description = "Dumps Kotlin import models as diagnostic ProtoJSON"
        task.notCompatibleWithConfigurationCache("Kotlin import model dump is a diagnostic POC")
    }

@DisableCachingByDefault(because = "Used for debugging and diagnostic purposes")
internal abstract class KotlinImportModelsDumpTask : DefaultTask() {
    private val outputDirectory = project.layout.buildDirectory.dir("kotlin-import-models")
    private val modelProvider = KotlinImportModelProvider(project)

    @get:Inject
    abstract val fileSystem: FileSystemOperations

    private data class CompilationModels(
        val dumpFileName: String,
        val compilationUnit: CompilationUnitModel,
        val compilerArguments: CompilerArgumentsModel,
        val dependencies: DependenciesModel,
        val compilerPluginDependencies: DependenciesModel,
        val executions: ExecutionsModel?,
        val runtimeDependencies: DependenciesModel?,
    )

    @TaskAction
    fun dumpModels() {
        val outputRoot = outputDirectory.get().asFile.toPath()
        if (outputRoot.exists()) fileSystem.delete { it.delete(outputRoot) }

        val base = produce("base") { modelProvider.baseInformation() }
        val projectModel = produce("projectInformation") { modelProvider.projectInformation() }
        val compilationModels = projectModel.compilationUnitIdsList.map { id ->
            val dumpFileName = produce("compilationUnitDumpFileName[${id.value}]") { modelProvider.compilationUnitDumpFileName(id) }
            val compilationUnit = produce("compilationUnit[${id.value}]") { modelProvider.compilationUnit(id) }
            val compilerArguments = produce("compilerArguments[${id.value}]") { modelProvider.compilerArguments(id) }
            fun dependencies(scope: DependenciesModel.Scope) = produce("dependencies[$scope][${id.value}]") {
                modelProvider.dependencies(DependenciesModelKt.parameters {
                    compilationUnitId = id
                    this.scope = scope
                    coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
                })
            }

            val isJvm = compilationUnit.platform == CompilationUnitModel.Platform.PLATFORM_JVM
            CompilationModels(
                dumpFileName,
                compilationUnit,
                compilerArguments,
                dependencies(DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE),
                dependencies(DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN),
                if (isJvm) produce("executions[${id.value}]") { modelProvider.executions(id) } else null,
                if (isJvm) dependencies(DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME) else null,
            )
        }

        write("base", outputRoot.resolve("base.json"), KotlinImportModelSerialization.toJson(base))
        write("projectInformation", outputRoot.resolve("project.json"), KotlinImportModelSerialization.toJson(projectModel))
        compilationModels.forEachIndexed { index, models ->
            val (dumpFileName, compilationUnit, compilerArguments, dependencies, compilerPluginDependencies) = models
            val fileName = "%03d-%s.json".format(Locale.ROOT, index, dumpFileName)
            write(
                "compilationUnit[${compilationUnit.parameters.compilationUnitId.value}]",
                outputRoot.resolve("compilation-units/$fileName"),
                KotlinImportModelSerialization.toJson(compilationUnit),
            )
            write(
                "compilerArguments[${compilerArguments.parameters.compilationUnitId.value}]",
                outputRoot.resolve("compiler-arguments/$fileName"),
                KotlinImportModelSerialization.toJson(compilerArguments),
            )
            write(
                "dependencies[${dependencies.parameters.compilationUnitId.value}]",
                outputRoot.resolve("dependencies/$fileName"),
                KotlinImportModelSerialization.toJson(dependencies),
            )
            write(
                "compilerPluginDependencies[${compilerPluginDependencies.parameters.compilationUnitId.value}]",
                outputRoot.resolve("compiler-plugin-dependencies/$fileName"),
                KotlinImportModelSerialization.toJson(compilerPluginDependencies),
            )
            models.executions?.let { executions ->
                write(
                    "executions[${executions.parameters.compilationUnitId.value}]",
                    outputRoot.resolve("executions/$fileName"),
                    KotlinImportModelSerialization.toJson(executions),
                )
            }
            models.runtimeDependencies?.let { runtimeDependencies ->
                write(
                    "runtimeDependencies[${runtimeDependencies.parameters.compilationUnitId.value}]",
                    outputRoot.resolve("runtime-dependencies/$fileName"),
                    KotlinImportModelSerialization.toJson(runtimeDependencies),
                )
            }
        }
    }

    private fun write(label: String, jsonFile: Path, json: String) {
        try {
            jsonFile.parent.createDirectories()
            jsonFile.writeText(json)
        } catch (failure: Exception) {
            throw GradleException("Failed to write Kotlin import model '$label'", failure)
        }
    }

    private inline fun <T> produce(label: String, action: () -> T): T = try {
        action()
    } catch (failure: Exception) {
        throw GradleException("Failed to produce Kotlin import model '$label'", failure)
    }
}
