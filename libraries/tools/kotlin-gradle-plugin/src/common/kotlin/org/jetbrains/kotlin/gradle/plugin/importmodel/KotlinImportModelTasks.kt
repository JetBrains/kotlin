/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.importmodel

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.TaskProvider
import org.gradle.work.DisableCachingByDefault
import org.jetbrains.kotlin.gradle.plugin.KotlinPluginLifecycle
import org.jetbrains.kotlin.gradle.plugin.KotlinProjectSetupAction
import org.jetbrains.kotlin.gradle.plugin.launchInStage
import org.jetbrains.kotlin.gradle.tasks.locateOrRegisterTask
import org.jetbrains.kotlin.importmodels.internal.KotlinImportModelSerialization
import org.jetbrains.kotlin.importmodels.proto.*
import java.nio.file.Path
import java.security.MessageDigest
import javax.inject.Inject
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes

/**
 * POC: Kotlin import models produced as regular Gradle task outputs.
 *
 * Every task input is a ProtoJSON rendering of the model computed lazily by [KotlinImportModelProvider].
 * Under the configuration cache the inputs are computed once at store time and restored on subsequent invocations,
 * so the (expensive) model computation is skipped entirely on a configuration-cache hit and the tasks are `UP-TO-DATE`.
 * The task action only wraps every model into a serialized [Result] `.pb` file that [KotlinModelBuilder] can hand out as is.
 */
internal const val GENERATE_KOTLIN_IMPORT_MODELS_TASK_NAME = "generateKotlinImportModels"
internal const val GENERATE_KOTLIN_IMPORT_MODEL_TASK_PREFIX = "generateKotlinImportModel"
private const val GENERATE_KOTLIN_IMPORT_PROJECT_MODELS_TASK_NAME = "generateKotlinImportProjectModels"

internal object KotlinImportModelFiles {
    const val ROOT_DIRECTORY = "kotlin/import-models"
    const val PROJECT_DIRECTORY = "project"
    const val COMPILATION_UNITS_DIRECTORY = "compilation-units"

    const val BASE = "base.pb"
    const val PROJECT_INFORMATION = "project.pb"
    const val COMPILATION_UNIT = "compilation-unit.pb"
    const val COMPILER_ARGUMENTS = "compiler-arguments.pb"
    const val EXECUTIONS = "executions.pb"
    const val COMPILE_DEPENDENCIES = "dependencies-compile.pb"
    const val RUNTIME_DEPENDENCIES = "dependencies-runtime.pb"
    const val COMPILER_PLUGIN_DEPENDENCIES = "dependencies-compiler-plugin.pb"

    fun rootDirectory(project: Project): Path = project.layout.buildDirectory.dir(ROOT_DIRECTORY).get().asFile.toPath()

    fun projectDirectory(project: Project): Path = rootDirectory(project).resolve(PROJECT_DIRECTORY)

    fun compilationUnitDirectory(project: Project, id: CompilationUnitId): Path =
        rootDirectory(project).resolve(COMPILATION_UNITS_DIRECTORY).resolve(compilationUnitDirectoryName(id))

    fun dependenciesFileName(scope: DependenciesModel.Scope): String? = when (scope) {
        DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE -> COMPILE_DEPENDENCIES
        DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME -> RUNTIME_DEPENDENCIES
        DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN -> COMPILER_PLUGIN_DEPENDENCIES
        else -> null
    }

    // Pure function of the ID so that the model builder can locate the outputs without touching the Kotlin model
    fun compilationUnitDirectoryName(id: CompilationUnitId): String {
        val readable = id.value.map { if (it.isLetterOrDigit() || it == '.' || it == '_' || it == '-') it else '_' }.joinToString("")
        val digest = MessageDigest.getInstance("SHA-1").digest(id.value.toByteArray()).take(4).joinToString("") { "%02x".format(it) }
        return "$readable-$digest"
    }
}

internal val KotlinImportModelTasksSetupAction = KotlinProjectSetupAction {
    val modelProvider = KotlinImportModelProvider(project)
    val generateAll = locateOrRegisterTask<DefaultTask>(GENERATE_KOTLIN_IMPORT_MODELS_TASK_NAME) { task ->
        task.group = "ide"
        task.description = "Generates all Kotlin import models as serialized protobuf files"
    }
    val projectDirectory = layout.buildDirectory.dir("${KotlinImportModelFiles.ROOT_DIRECTORY}/${KotlinImportModelFiles.PROJECT_DIRECTORY}")
    val generateProjectModels = tasks.register(
        GENERATE_KOTLIN_IMPORT_PROJECT_MODELS_TASK_NAME,
        KotlinImportProjectModelsTask::class.java,
    ) { task ->
        task.description = "Generates project-level Kotlin import models as serialized protobuf files"
        task.base.set(provider { KotlinImportModelSerialization.toJson(modelProvider.baseInformation()) })
        task.projectInformation.set(provider { KotlinImportModelSerialization.toJson(modelProvider.projectInformation()) })
        task.outputDirectory.set(projectDirectory)
    }
    generateAll.configure { it.dependsOn(generateProjectModels) }

    launchInStage(KotlinPluginLifecycle.Stage.AfterFinaliseCompilations) {
        modelProvider.projectInformation().compilationUnitIdsList.forEach { id ->
            val generateUnitModels = registerCompilationUnitModelsTask(modelProvider, id)
            generateAll.configure { it.dependsOn(generateUnitModels) }
        }
    }
}

private fun Project.registerCompilationUnitModelsTask(
    modelProvider: KotlinImportModelProvider,
    id: CompilationUnitId,
): TaskProvider<KotlinImportCompilationUnitModelsTask> {
    val isJvm = modelProvider.compilationUnitPlatform(id) == CompilationUnitModel.Platform.PLATFORM_JVM
    val outputDirectory = layout.buildDirectory.dir(
        "${KotlinImportModelFiles.ROOT_DIRECTORY}/${KotlinImportModelFiles.COMPILATION_UNITS_DIRECTORY}/" +
                KotlinImportModelFiles.compilationUnitDirectoryName(id)
    )
    fun dependencies(scope: DependenciesModel.Scope) = provider {
        KotlinImportModelSerialization.toJson(
            modelProvider.dependencies(DependenciesModelKt.parameters {
                compilationUnitId = id
                this.scope = scope
                coverage = DependenciesModel.Coverage.DEPENDENCY_COVERAGE_ALL
            })
        )
    }
    return tasks.register(modelProvider.compilationUnitTaskName(id), KotlinImportCompilationUnitModelsTask::class.java) { task ->
        task.description = "Generates Kotlin import models of compilation unit '${id.value}' as serialized protobuf files"
        task.compilationUnitId.set(id.value)
        task.compilationUnit.set(provider { KotlinImportModelSerialization.toJson(modelProvider.compilationUnit(id)) })
        task.compilerArguments.set(provider { KotlinImportModelSerialization.toJson(modelProvider.compilerArguments(id)) })
        task.compileDependencies.set(dependencies(DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILE))
        task.compilerPluginDependencies.set(dependencies(DependenciesModel.Scope.DEPENDENCY_SCOPE_COMPILER_PLUGIN))
        if (isJvm) {
            task.executions.set(provider { KotlinImportModelSerialization.toJson(modelProvider.executions(id)) })
            task.runtimeDependencies.set(dependencies(DependenciesModel.Scope.DEPENDENCY_SCOPE_RUNTIME))
        }
        task.outputDirectory.set(outputDirectory)
    }
}

@DisableCachingByDefault(because = "Outputs contain absolute paths; the POC relies on up-to-date checks and the configuration cache")
internal abstract class KotlinImportProjectModelsTask : DefaultTask() {
    init {
        group = "ide"
    }

    @get:Input
    abstract val base: Property<String>

    @get:Input
    abstract val projectInformation: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val fileSystem: FileSystemOperations

    @TaskAction
    fun generate() {
        val outputRoot = outputDirectory.get().asFile.toPath()
        fileSystem.delete { it.delete(outputRoot) }
        outputRoot.writeImportModel(KotlinImportModelFiles.BASE) { modelResultFromJson(base.get(), BaseModel.newBuilder()) }
        outputRoot.writeImportModel(KotlinImportModelFiles.PROJECT_INFORMATION) {
            modelResultFromJson(projectInformation.get(), ProjectModel.newBuilder())
        }
    }
}

@DisableCachingByDefault(because = "Outputs contain absolute paths; the POC relies on up-to-date checks and the configuration cache")
internal abstract class KotlinImportCompilationUnitModelsTask : DefaultTask() {
    init {
        group = "ide"
    }

    @get:Input
    abstract val compilationUnitId: Property<String>

    @get:Input
    abstract val compilationUnit: Property<String>

    @get:Input
    abstract val compilerArguments: Property<String>

    @get:Input
    abstract val compileDependencies: Property<String>

    @get:Input
    abstract val compilerPluginDependencies: Property<String>

    @get:Input
    @get:Optional
    abstract val executions: Property<String>

    @get:Input
    @get:Optional
    abstract val runtimeDependencies: Property<String>

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val fileSystem: FileSystemOperations

    @TaskAction
    fun generate() {
        val outputRoot = outputDirectory.get().asFile.toPath()
        fileSystem.delete { it.delete(outputRoot) }
        outputRoot.writeImportModel(KotlinImportModelFiles.COMPILATION_UNIT) {
            modelResultFromJson(compilationUnit.get(), CompilationUnitModel.newBuilder())
        }
        outputRoot.writeImportModel(KotlinImportModelFiles.COMPILER_ARGUMENTS) {
            modelResultFromJson(compilerArguments.get(), CompilerArgumentsModel.newBuilder())
        }
        outputRoot.writeImportModel(KotlinImportModelFiles.COMPILE_DEPENDENCIES) {
            modelResultFromJson(compileDependencies.get(), DependenciesModel.newBuilder())
        }
        outputRoot.writeImportModel(KotlinImportModelFiles.COMPILER_PLUGIN_DEPENDENCIES) {
            modelResultFromJson(compilerPluginDependencies.get(), DependenciesModel.newBuilder())
        }
        executions.orNull?.let { json ->
            outputRoot.writeImportModel(KotlinImportModelFiles.EXECUTIONS) { modelResultFromJson(json, ExecutionsModel.newBuilder()) }
        }
        runtimeDependencies.orNull?.let { json ->
            outputRoot.writeImportModel(KotlinImportModelFiles.RUNTIME_DEPENDENCIES) { modelResultFromJson(json, DependenciesModel.newBuilder()) }
        }
    }
}

private inline fun Path.writeImportModel(fileName: String, result: KotlinImportModelSerialization.() -> ByteArray) {
    try {
        val bytes = KotlinImportModelSerialization.result()
        createDirectories()
        resolve(fileName).writeBytes(bytes)
    } catch (failure: Exception) {
        throw GradleException("Failed to write Kotlin import model '$fileName'", failure)
    }
}
