/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("MemberVisibilityCanBePrivate")

package org.jetbrains.kotlin.gradle.tasks.configuration

import org.gradle.api.Project
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.dsl.KaptExtensionConfig
import org.jetbrains.kotlin.gradle.dsl.topLevelExtension
import org.jetbrains.kotlin.gradle.internal.*
import org.jetbrains.kotlin.gradle.internal.Kapt3GradleSubplugin.Companion.disableClassloaderCacheForProcessors
import org.jetbrains.kotlin.gradle.internal.kapt.KaptProperties
import org.jetbrains.kotlin.gradle.internal.kapt.incremental.CLASS_STRUCTURE_ARTIFACT_TYPE
import org.jetbrains.kotlin.gradle.internal.kapt.incremental.StructureTransformAction
import org.jetbrains.kotlin.gradle.plugin.AbstractKotlinAndroidPluginWrapper
import org.jetbrains.kotlin.gradle.plugin.KaptExtension
import org.jetbrains.kotlin.gradle.plugin.diagnostics.kotlinToolingDiagnosticsCollectorProvider
import org.jetbrains.kotlin.gradle.plugin.diagnostics.setupKotlinToolingDiagnosticsParameters
import org.jetbrains.kotlin.gradle.plugin.diagnostics.toolingDiagnosticsContext
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.tasks.toCompilerPluginOptions
import org.jetbrains.kotlin.gradle.utils.*
import java.io.File

internal open class KaptConfig<TASK : KaptTask>(
    project: Project,
    protected val ext: KaptExtensionConfig,
) : TaskConfigAction<TASK>(project) {

    init {
        configureTaskProvider { taskProvider ->
            val kaptClasspathSnapshot = getKaptClasspathSnapshot(taskProvider)

            taskProvider.configure { task ->
                task.verbose.set(KaptTask.queryKaptVerboseProperty(project))

                task.isIncremental = KaptProperties.isIncrementalKapt(project).get()
                task.useBuildCache = ext.useBuildCache

                task.includeCompileClasspath.set(
                    project.provider { ext.includeCompileClasspath }.orElse(KaptProperties.isIncludeCompileClasspath(project))
                )
                task.classpathStructure.from(kaptClasspathSnapshot)

                task.localStateDirectories.from({ task.incAptCache.orNull })
                task.onlyIf {
                    it as KaptTask
                    it.includeCompileClasspath.get() || !it.kaptClasspath.isEmpty
                }
            }
        }
    }

    internal constructor(
        project: Project,
        kaptGenerateStubsTask: TaskProvider<KaptGenerateStubsTask>,
        ext: KaptExtensionConfig,
    ) : this(project, ext) {
        configureTask { task ->
            task.compiledSources
                .from(
                    kaptGenerateStubsTask.flatMap { it.kotlinCompileDestinationDirectory },
                    { kaptGenerateStubsTask.get().javaOutputDir.takeIf { it.isPresent } }
                )
                .disallowChanges()
            task.sourceSetName.value(kaptGenerateStubsTask.flatMap { it.sourceSetName }).disallowChanges()


            val kaptSources = objectFactory.fileCollection()
                .from(kaptGenerateStubsTask.map { it.javaSources }, task.stubsDir)
                .asFileTree
                .matching { it.include("**/*.java") }
                .filter {
                    it.exists() &&
                            !isAncestor(task.destinationDir.get().asFile, it) &&
                            !isAncestor(task.classesDir.get().asFile, it)
                }
            task.source.from(kaptSources).disallowChanges()
        }
    }

    private fun getKaptClasspathSnapshot(taskProvider: TaskProvider<TASK>): FileCollection? {
        return if (KaptProperties.isIncrementalKapt(project).get()) {
            maybeRegisterTransform(project)

            val classStructureConfiguration = project.configurations.detachedResolvable()

            // Wrap the `kotlinCompile.classpath` into a file collection, so that, if the classpath is represented by a configuration,
            // the configuration is not extended (via extendsFrom, which normally happens when one configuration is _added_ into another)
            // but is instead included as the (lazily) resolved files. This is needed because the class structure configuration doesn't have
            // the attributes that are potentially needed to resolve dependencies on MPP modules, and the classpath configuration does.
            classStructureConfiguration.dependencies.addLater(
                taskProvider.map { task ->
                    project.dependencies.create(project.files({ task.classpath }))
                }
            )
            classStructureConfiguration.incoming.artifactView { viewConfig ->
                viewConfig.attributes.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, CLASS_STRUCTURE_ARTIFACT_TYPE)
            }.files
        } else null
    }

    private fun maybeRegisterTransform(project: Project) {
        if (!project.extensions.extraProperties.has("KaptStructureTransformAdded")) {
            project.dependencies.registerTransformForArtifactType(
                StructureTransformAction::class.java,
                fromArtifactType = ArtifactTypeDefinition.JAR_TYPE,
                toArtifactType = CLASS_STRUCTURE_ARTIFACT_TYPE,
            )

            project.dependencies.registerTransformForArtifactType(
                StructureTransformAction::class.java,
                fromArtifactType = ArtifactTypeDefinition.DIRECTORY_TYPE,
                toArtifactType = CLASS_STRUCTURE_ARTIFACT_TYPE,
            )

            project.extensions.extraProperties["KaptStructureTransformAdded"] = true
        }
    }

    internal fun getJavaOptions(defaultJavaSourceCompatibility: Provider<String>): Provider<Map<String, String>> {
        return providers.provider {
            ext.getJavacOptions().toMutableMap().also { result ->
                if ("-source" in result || "--source" in result || "--release" in result) return@also

                if (defaultJavaSourceCompatibility.isPresent) {
                    val atLeast12Java = System.getProperty("java.version").split('.').first().toInt() >= 12
                    val sourceOptionKey = if (atLeast12Java) {
                        "--source"
                    } else {
                        "-source"
                    }
                    result[sourceOptionKey] = defaultJavaSourceCompatibility.get()
                }
            }
        }
    }
}

//Have to avoid using FileUtil because it is required system property reading that is not allowed for configuration cache
private fun isAncestor(dir: File, file: File): Boolean {
    val path = file.normalize().absolutePath
    val prefix = dir.normalize().absolutePath
    val pathLength = path.length
    val prefixLength = prefix.length
    val caseSensitive = true
    return if (prefixLength == 0) {
        true
    } else if (prefixLength > pathLength) {
        false
    } else if (!path.regionMatches(0, prefix, 0, prefixLength, ignoreCase = !caseSensitive)) {
        return false
    } else if (pathLength == prefixLength) {
        return true
    } else {
        val lastPrefixChar: Char = prefix[prefixLength - 1]
        var slashOrSeparatorIdx = prefixLength
        if (lastPrefixChar == '/' || lastPrefixChar == File.separatorChar) {
            slashOrSeparatorIdx = prefixLength - 1
        }
        val next1 = path[slashOrSeparatorIdx]
        return !(next1 != '/' && next1 != File.separatorChar)
    }
}

internal class KaptWithoutKotlincConfig : KaptConfig<KaptWithoutKotlincTask> {

    init {
        // The task can be registered through KotlinJvmFactory without the Kotlin plugin, so KotlinToolingDiagnosticsSetupAction
        // may not run. The service is registered here, outside the task configuration action, as that configures the task container.
        val toolingDiagnosticsCollector = project.kotlinToolingDiagnosticsCollectorProvider
        val toolingDiagnosticsContext = project.toolingDiagnosticsContext
        configureTask { task ->
            task.addJdkClassesToClasspath.set(
                project.providers.provider {
                    project.plugins.none { it is AbstractKotlinAndroidPluginWrapper }
                }
            )
            task.kaptJars.from(project.configurations.getByName(Kapt3GradleSubplugin.KAPT_WORKER_DEPENDENCIES_CONFIGURATION_NAME))
            task.usesService(toolingDiagnosticsCollector)
            task.setupKotlinToolingDiagnosticsParameters(toolingDiagnosticsCollector, toolingDiagnosticsContext)
            task.mapDiagnosticLocations = ext.mapDiagnosticLocations
            task.showProcessorStats.convention(ext.showProcessorStats)
            task.stubGenerationScheme.convention(ext.stubGenerationScheme)
            if (ext is KaptExtension) {
                task.annotationProcessorFqNames.set(providers.provider {
                    ext.processors.split(',').filter { it.isNotEmpty() }
                })
            }
            task.disableClassloaderCacheForProcessors = project.disableClassloaderCacheForProcessors()
            task.detectMemoryLeaks.convention(
                providers.provider { KaptDetectMemoryLeaksMode.fromExtensionValue(ext.detectMemoryLeaks) }
            )
            task.classLoadersCacheSize = KaptProperties.getClassloadersCacheSize(project).get()
            task.isolateProcessorsFromBuildClasspath.set(KaptProperties.isIsolateProcessorsFromBuildClasspath(project))
            task.javacOptions.set(getJavaOptions(task.defaultJavaSourceCompatibility))
        }
    }

    constructor(
        project: Project,
        kaptGenerateStubsTask: TaskProvider<KaptGenerateStubsTask>,
        ext: KaptExtensionConfig,
    ) : super(project, kaptGenerateStubsTask, ext) {
        project.configurations.findResolvable(Kapt3GradleSubplugin.KAPT_WORKER_DEPENDENCIES_CONFIGURATION_NAME)
            ?: project.configurations.createResolvable(Kapt3GradleSubplugin.KAPT_WORKER_DEPENDENCIES_CONFIGURATION_NAME).apply {
                dependencies.addAllLater(project.listProperty {
                    val kaptDependency = "org.jetbrains.kotlin:kotlin-annotation-processing-gradle:${project.getKotlinPluginVersion()}"
                    listOf(
                        project.dependencies.create(kaptDependency),
                    )
                }.also {
                    it.add(project.topLevelExtension.coreKotlinLibrariesVersion.map { version ->
                        project.dependencies.kotlinDependency("kotlin-stdlib", version)
                    })
                })
            }

        // With kapt.classfile.apt, the processors run over the stub task's classfiles and origin files, without javac.
        if (KaptProperties.isClassfileApt(project).get()) {
            configureTask { task ->
                val classes = kaptGenerateStubsTask.flatMap { it.destinationDirectory }
                task.classfileAptClasses.set(classes)
                task.inputs.property("kapt.classfile.apt", true)
                // The classfiles as the model reads them, without META-INF (the worker still gets the whole directory).
                val classfiles = classes.map { dir -> dir.asFileTree.matching { it.include("**/*.class").exclude("META-INF/**") } }
                // The origin files only: the Java stubs of a fallback are in `source`, their `.kapt_metadata` are no input, as without
                // the switch.
                val origins = kaptGenerateStubsTask.flatMap { it.stubsDir }
                    .map { dir -> dir.asFileTree.matching { it.include("**/*.kapt_origin") } }
                task.inputs.files(classfiles, origins)
                    .withPropertyName("classfileAptStubs")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
            }
        }

        configureTask { task ->
            task.addJdkClassesToClasspath.set(
                project.providers.provider {
                    project.plugins.none { it is AbstractKotlinAndroidPluginWrapper }
                }
            )
            task.kaptJars.from(project.configurations.getByName(Kapt3GradleSubplugin.KAPT_WORKER_DEPENDENCIES_CONFIGURATION_NAME))
        }
    }

    constructor(project: Project, ext: KaptExtensionConfig) : super(project, ext) {
        configureTask { task ->
            val kotlinSourceDir = objectFactory.fileCollection().from(task.kotlinSourcesDestinationDir)
            if (ext is KaptExtension) {
                val nonAndroidDslOptions = getNonAndroidDslApOptions(ext, project, kotlinSourceDir)
                task.kaptPluginOptions.add(nonAndroidDslOptions.toCompilerPluginOptions())
            }
        }
    }
}
