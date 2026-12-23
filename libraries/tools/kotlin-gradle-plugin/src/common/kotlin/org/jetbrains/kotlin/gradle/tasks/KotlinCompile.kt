/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.tasks

import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.FileCollection
import org.gradle.api.file.FileTreeElement
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.provider.SetProperty
import org.gradle.api.specs.Spec
import org.gradle.api.tasks.*
import org.gradle.api.tasks.util.PatternFilterable
import org.gradle.work.Incremental
import org.gradle.work.InputChanges
import org.gradle.work.NormalizeLineEndings
import org.gradle.workers.WorkerExecutor
import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.compilerRunner.GradleCompilerEnvironment
import org.jetbrains.kotlin.compilerRunner.IncrementalCompilationEnvironment
import org.jetbrains.kotlin.compilerRunner.OutputItemsCollectorImpl
import org.jetbrains.kotlin.config.JvmTarget
import org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.*
import org.jetbrains.kotlin.gradle.dsl.jvm.JvmTargetValidationMode
import org.jetbrains.kotlin.gradle.internal.UnsupportedKotlinLanguageVersionsMetadata
import org.jetbrains.kotlin.gradle.internal.UnsupportedKotlinLanguageVersionsMetadata.UnsupportedKotlinLanguageVersionMetadata
import org.jetbrains.kotlin.gradle.internal.tasks.allOutputFiles
import org.jetbrains.kotlin.gradle.logging.GradleErrorMessageCollector
import org.jetbrains.kotlin.gradle.logging.GradlePrintingMessageCollector
import org.jetbrains.kotlin.gradle.logging.kotlinDebug
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext.Companion.create
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.DeprecatedKotlinVersionKotlinDsl
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsSeverity
import org.jetbrains.kotlin.gradle.report.BuildReportMode
import org.jetbrains.kotlin.gradle.tasks.internal.KotlinJvmOptionsCompat
import org.jetbrains.kotlin.gradle.utils.*
import org.jetbrains.kotlin.incremental.ClasspathChanges
import org.jetbrains.kotlin.incremental.ClasspathChanges.ClasspathSnapshotEnabled.IncrementalRun.NoChanges
import org.jetbrains.kotlin.incremental.ClasspathChanges.ClasspathSnapshotEnabled.IncrementalRun.ToBeComputedByIncrementalCompiler
import org.jetbrains.kotlin.incremental.ClasspathChanges.ClasspathSnapshotEnabled.NotAvailableDueToMissingClasspathSnapshot
import org.jetbrains.kotlin.incremental.ClasspathChanges.ClasspathSnapshotEnabled.NotAvailableForNonIncrementalRun
import org.jetbrains.kotlin.incremental.ClasspathSnapshotFiles
import org.jetbrains.kotlin.incremental.IncrementalCompilationFeatures
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import java.io.File
import javax.inject.Inject

@CacheableTask
abstract class KotlinCompile @Inject constructor(
    final override val compilerOptions: KotlinJvmCompilerOptions,
    workerExecutor: WorkerExecutor,
    objectFactory: ObjectFactory,
) : AbstractKotlinCompile<K2JVMCompilerArguments>(objectFactory, workerExecutor),
    K2MultiplatformCompilationTask,
    @Suppress("TYPEALIAS_EXPANSION_DEPRECATION_ERROR") KotlinJvmCompileDsl {

    @Suppress("DEPRECATION_ERROR")
    @Deprecated(
        message = KOTLIN_OPTIONS_DEPRECATION_MESSAGE,
        level = DeprecationLevel.ERROR,
    )
    final override val kotlinOptions: KotlinJvmOptions = KotlinJvmOptionsCompat(
        { this },
        compilerOptions
    )

    @get:Nested
    override val multiplatformStructure: K2MultiplatformStructure = objectFactory.newInstance()

    /** A package prefix that is used for locating Java sources in a directory structure with non-full-depth packages.
     *
     * Example: a Java source file with `package com.example.my.package` is located in directory `src/main/java/my/package`.
     * Then, for the Kotlin compilation to locate the source file, use package prefix `"com.example"` */
    @get:Input
    @get:Optional
    var javaPackagePrefix: String? = null

    @get:Input
    var usePreciseJavaTracking: Boolean = true
        set(value) {
            field = value
            logger.kotlinDebug { "Set $this.usePreciseJavaTracking=$value" }
        }

    @get:Internal // To support compile avoidance (ClasspathSnapshotProperties.classpathSnapshot will be used as input instead)
    abstract override val libraries: ConfigurableFileCollection

    @get:Input
    internal val useFirRunner: Property<Boolean> = objectFactory.propertyWithConvention(false)

    @get:Input
    internal val enableJvmClasspathMetadata: Property<Boolean> = objectFactory.propertyWithConvention(false)

    /** Mirrors `modularity.inferModulePath` of the associated `JavaCompile` task. */
    @get:Input
    internal val inferModulePath: Property<Boolean> = objectFactory.propertyWithConvention(false)

    /**
     * Whether `module-info.java` is in a source directory of the associated Java source set, whatever the source filters.
     * Unless `setSource` is called on the `JavaCompile` task, those are the source roots where Gradle looks for it.
     */
    @get:Input
    internal val hasJavaModuleSource: Property<Boolean> = objectFactory.propertyWithConvention(false)

    @get:Nested
    abstract val classpathSnapshotProperties: ClasspathSnapshotProperties

    /** Properties related to the classpath snapshots based incremental compilation feature. */
    abstract class ClasspathSnapshotProperties {
        @get:Classpath
        @get:NormalizeLineEndings
        @get:Incremental
        @get:Optional // Set if useClasspathSnapshot == true
        abstract val classpathSnapshot: ConfigurableFileCollection
    }

    override val incrementalProps: List<FileCollection>
        get() = listOf(
            sources,
            javaSources,
            scriptSources,
            commonSourceSet,
            classpathSnapshotProperties.classpathSnapshot
        )

    @get:Internal
    final override val defaultKotlinJavaToolchain: Provider<DefaultKotlinJavaToolchain> = objectFactory
        .propertyWithNewInstance({ compilerOptions })

    final override val kotlinJavaToolchainProvider: Provider<out KotlinJavaToolchain> = defaultKotlinJavaToolchain

    @get:Internal
    internal abstract val associatedJavaCompileTaskTargetCompatibility: Property<String>

    @get:Internal
    internal abstract val associatedJavaCompileTaskName: Property<String>


    @get:Internal
    internal val scriptDefinitions: ConfigurableFileCollection = objectFactory.fileCollection()

    @get:Internal
    internal val kotlinDslPluginIsPresent: Property<Boolean> = objectFactory.propertyWithConvention(false)

    @get:Internal
    internal abstract val kotlinCompilerVersion: Property<KotlinToolingVersion>

    @get:Internal
    internal abstract val kotlinPluginVersion: Property<KotlinToolingVersion>

    @get:Input
    @get:Optional
    internal val scriptExtensions: SetProperty<String> = objectFactory.setPropertyWithLazyValue {
        scriptDefinitions
            .map { definitionFile ->
                definitionFile.readLines().filter(String::isNotBlank)
            }
            .flatten()
    }

    private class ScriptFilterSpec(
        private val scriptExtensions: SetProperty<String>,
    ) : Spec<FileTreeElement> {
        override fun isSatisfiedBy(element: FileTreeElement): Boolean {
            val extensions = scriptExtensions.get()
            return extensions.isNotEmpty() &&
                    (element.isDirectory || extensions.contains(element.file.extension))
        }
    }

    private val scriptSourceFiles = objectFactory.fileCollection()

    @get:InputFiles
    @get:SkipWhenEmpty
    @get:IgnoreEmptyDirectories
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    internal open val scriptSources: FileCollection = scriptSourceFiles
        .asFileTree
        .matching { patternFilterable ->
            patternFilterable.include(ScriptFilterSpec(scriptExtensions))
        }

    init {
        incremental = true
    }

    override fun skipCondition(): Boolean = sources.isEmpty && scriptSources.isEmpty

    /**
     * Workaround for those "nasty" plugins that are adding 'freeCompilerArgs' on task execution phase.
     * With properties api it is not possible to update property value after task configuration is finished.
     *
     * Marking it as `@Internal` as anyway on the configuration phase, when Gradle does task inputs snapshot,
     * this input will always be empty.
     */
    @get:Internal
    internal var executionTimeFreeCompilerArgs: List<String>? = null

    override fun createCompilerArguments(
        context: KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext,
    ): K2JVMCompilerArguments = context.create<K2JVMCompilerArguments> {
        primitive { args ->
            args.multiPlatform = multiPlatformEnabled.get()

            args.pluginOptions = (pluginOptions.toSingleCompilerPluginOptions() + kotlinPluginData?.orNull?.options)
                .arguments.toTypedArray()

            args.destinationAsFile = destinationDirectory.get().asFile

            args.javaPackagePrefix = javaPackagePrefix

            if (compilerOptions.usesK2.get() && multiPlatformEnabled.get()) {
                args.fragments = multiplatformStructure.fragmentsCompilerArgs
                args.fragmentRefines = multiplatformStructure.fragmentRefinesCompilerArgs
            }

            if (reportingSettings().buildReportMode == BuildReportMode.VERBOSE) {
                args.reportPerf = true
            }

            KotlinJvmCompilerOptionsHelper.fillCompilerArguments(compilerOptions, args)

            requireNotNull(args.moduleName)

            val localExecutionTimeFreeCompilerArgs = executionTimeFreeCompilerArgs
            if (localExecutionTimeFreeCompilerArgs != null) {
                args.freeArgs = localExecutionTimeFreeCompilerArgs
            }

            overrideXJvmDefaultInPresenceOfKotlinDslPlugin(args)

            explicitApiMode.orNull?.run { args.explicitApi = toCompilerValue() }
            returnValueCheckerMode.orNull?.run { args.returnValueChecker = toCompilerValue() }

            if (useFirRunner.get()) {
                val languageVersion = compilerOptions.languageVersionFromFreeArgsOrOptions() ?: defaultKotlinVersion
                @OptIn(RemovedCompilerArgument::class)
                if (languageVersion < KotlinVersion.V2_0) {
                    reportDiagnostic(
                        KotlinToolingDiagnostics.IcFirMisconfigurationLV(
                            taskPath = path,
                            languageVersion = languageVersion
                        )
                    )
                }

                @Suppress("DEPRECATION")
                args.useFirIC = true
            }

            args.separateKmpCompilationScheme = separateKmpCompilation.get()
        }

        pluginClasspath { args ->
            args.pluginClasspaths = runSafe {
                listOfNotNull(
                    pluginClasspath, kotlinPluginData?.orNull?.classpath
                ).reduce(FileCollection::plus).toPathsArray()
            } ?: emptyArray()
        }

        dependencyClasspath { args ->
            args.friendPaths = friendPaths.toPathsArray()
            args.classpathAsList = runSafe {
                libraries.toList().filter { it.exists() }
            }.orEmpty()
            args.javaModulePath = inferredJavaModulePath(args.classpathAsList, args.freeArgs)
        }

        sources { args ->
            val sourcesFiles = sources.asFileTree.files.toList()
            val javaSourcesFiles = javaSources.files.toList()
            val scriptSourcesFiles = scriptSources.asFileTree.files.toList()

            if (multiPlatformEnabled.get()) {
                if (compilerOptions.usesK2.get()) {
                    args.fragmentSources = multiplatformStructure.fragmentSourcesCompilerArgs(sourcesFiles, sourceFileFilter)
                    if (separateKmpCompilation.get()) {
                        args.fragmentDependencies = multiplatformStructure.fragmentDependenciesCompilerArgs
                        args.fragmentFriendDependencies = multiplatformStructure.fragmentFriendsCompilerArgs
                    } else {
                        args.fragmentDependencies = emptyArray()
                        args.fragmentFriendDependencies = emptyArray()
                    }
                    if (isIncrementalCompilationEnabled() && enableUnsafeIncrementalCompilationForMultiplatform.get() && enableJvmClasspathMetadata.get()) {
                        args.useMetadataOnIncrementalClasspath = true
                    }
                } else {
                    args.commonSources = commonSourceSet.asFileTree.toPathsArray()
                }
            }

            if (logger.isInfoEnabled) {
                logger.info("Kotlin source files: ${sourcesFiles.joinToString()}")
                logger.info("Java source files: ${javaSourcesFiles.joinToString()}")
                logger.info("Script source files: ${scriptSourcesFiles.joinToString()}")
                logger.info("Script file extensions: ${scriptExtensions.get().joinToString()}")
            }

            args.freeArgs += (scriptSourcesFiles + javaSourcesFiles + sourcesFiles).map { it.absolutePath }
        }
    }

    /**
     * KT-79851: Validates the Kotlin versions (API and language) when the Kotlin DSL plugin is present to simplify resolution.
     * The check itself together with the related code generator may look overcomplicated.
     * Though, they are such to properly check in regard to a custom compiler version set via BTA.
     *
     * KT-80931: For a compiler newer than KGP, deprecations missing from the metadata are predicted.
     * Removals are left to the compiler.
     *
     * @param args Kotlin JVM compiler arguments used to determine API and language versions.
     */
    private fun validateKotlinVersionsInPresenceOfKotlinDslPlugin(args: K2JVMCompilerArguments) {
        if (!kotlinDslPluginIsPresent.get()) return

        val pluginVersion = kotlinPluginVersion.get()
        val compilerVersion = kotlinCompilerVersion.orNull ?: pluginVersion

        val deprecatedVersions = buildList {
            // null means the default version which is always supported
            val apiVersion = args.apiVersion?.toKotlinVersionOrNull()
            val apiVersionSeverity = apiVersion?.kotlinDslDeprecationSeverity(compilerVersion, pluginVersion)
            if (apiVersion != null && apiVersionSeverity != null) {
                add(DeprecatedKotlinVersionKotlinDsl.VersionMetadata(apiVersion, "API", "apiVersion", apiVersionSeverity))
            }
            // null means the default version which is always supported
            val languageVersion = args.languageVersion?.toKotlinVersionOrNull()
            val languageVersionSeverity = languageVersion?.kotlinDslDeprecationSeverity(compilerVersion, pluginVersion)
            if (languageVersion != null && languageVersionSeverity != null) {
                add(
                    DeprecatedKotlinVersionKotlinDsl.VersionMetadata(
                        languageVersion,
                        "language",
                        "languageVersion",
                        languageVersionSeverity
                    )
                )
            }
        }

        if (deprecatedVersions.isNotEmpty()) {
            reportDiagnostic(DeprecatedKotlinVersionKotlinDsl(deprecatedVersions, firstNonDeprecatedVersion(compilerVersion, pluginVersion)))
        }
    }

    private fun overrideXJvmDefaultInPresenceOfKotlinDslPlugin(
        args: K2JVMCompilerArguments,
    ) {
        val kotlinCompilerVersion = kotlinCompilerVersion.orNull
        val shouldSkipCheck = kotlinCompilerVersion != null &&
                kotlinCompilerVersion <= KotlinToolingVersion(2, 2, 19, null)
        if (!shouldSkipCheck && kotlinDslPluginIsPresent.get() && args.freeArgs.any { it.startsWith("-Xjvm-default") }) {
            val xJvmDefaultArg = args.freeArgs.first { it.startsWith("-Xjvm-default") }
            val xJvmDefaultArgValue = xJvmDefaultArg.substringAfter("=")

            if (args.jvmDefaultStable != null) {
                logger.info("Stable '-jvm-default' argument is configured in the presence of 'kotlin-dsl' plugin, no need to override.")
                args.freeArgs = args.freeArgs - xJvmDefaultArg
                return
            }

            // For mapping see 'org.jetbrains.kotlin.config.JvmDefaultMode'
            val jvmDefaultArgValue = when (xJvmDefaultArgValue) {
                "disable" -> JvmDefaultMode.DISABLE
                "all-compatibility" -> JvmDefaultMode.ENABLE
                "all" -> JvmDefaultMode.NO_COMPATIBILITY
                else -> {
                    logger.warn(
                        "Could not map '$xJvmDefaultArg' value to stable '-jvm-default' argument value. Please open a new Kotlin issue."
                    )
                    return
                }
            }

            logger.info(
                "Overriding '$xJvmDefaultArg' to stable compiler plugin argument '-jvm-default=${jvmDefaultArgValue.compilerArgument}' " +
                        "in the presence of 'kotlin-dsl' plugin."
            )
            args.jvmDefaultStable = jvmDefaultArgValue.compilerArgument
            args.freeArgs = args.freeArgs - xJvmDefaultArg
        }
    }

    private val projectRootDir = project.rootDir

    override fun callCompilerAsync(
        args: K2JVMCompilerArguments,
        inputChanges: InputChanges,
        taskOutputsBackup: TaskOutputsBackup?,
    ) {
        validateKotlinAndJavaHasSameTargetCompatibility(args)
        validateKotlinVersionsInPresenceOfKotlinDslPlugin(args)

        val gradlePrintingMessageCollector = GradlePrintingMessageCollector(logger, args.allWarningsAsErrors)
        val gradleMessageCollector =
            GradleErrorMessageCollector(
                logger, gradlePrintingMessageCollector
            )
        val outputItemCollector = OutputItemsCollectorImpl()
        val compilerRunner = compilerRunner.get()

        val icEnv = if (isIncrementalCompilationEnabled()) {
            logger.info(USING_JVM_INCREMENTAL_COMPILATION_MESSAGE)

            IncrementalCompilationEnvironment(
                changedFiles = getChangedFiles(inputChanges, incrementalProps),
                classpathChanges = getClasspathChanges(inputChanges),
                workingDir = taskBuildCacheableOutputDirectory.get().asFile,
                rootProjectDir = projectRootDir,
                buildDir = projectLayout.buildDirectory.getFile(),
                multiModuleICSettings = multiModuleICSettings,
                icFeatures = makeIncrementalCompilationFeatures(),
                useJvmFirRunner = useFirRunner.get(),
            )
        } else null

        val environment = GradleCompilerEnvironment(
            defaultCompilerClasspath, gradleMessageCollector, outputItemCollector,
            outputFiles = allOutputFiles(),
            reportingSettings = reportingSettings(),
            icEventReport = icEventReport.get(),
            incrementalCompilationEnvironment = icEnv,
            kotlinScriptExtensions = scriptExtensions.get().toTypedArray(),
            compilerArgumentsLogLevel = kotlinCompilerArgumentsLogLevel.get(),
            toolingDiagnosticsCollector = toolingDiagnosticsCollector,
            toolingDiagnosticsContext = toolingDiagnosticsContext,
        )
        compilerRunner.runJvmCompilerAsync(
            args,
            environment,
            defaultKotlinJavaToolchain.get().buildJvm.get().javaHome,
            taskOutputsBackup
        )
        compilerRunner.errorsFiles?.let { gradleMessageCollector.flush(it) }
    }

    private fun validateKotlinAndJavaHasSameTargetCompatibility(
        args: K2JVMCompilerArguments,
    ) {
        // Skip check in KMP projects and no Java sources
        if (multiplatformStructure.fragments.get().isNotEmpty() &&
            javaSources.isEmpty
        ) return

        val severity = when (jvmTargetValidationMode.get()) {
            JvmTargetValidationMode.ERROR -> KotlinToolingDiagnosticsSeverity.FATAL
            JvmTargetValidationMode.WARNING -> KotlinToolingDiagnosticsSeverity.WARNING
            else -> return
        }

        associatedJavaCompileTaskTargetCompatibility.orNull?.let { targetCompatibility ->
            val normalizedJavaTarget = when (targetCompatibility) {
                "6" -> "1.6"
                "7" -> "1.7"
                "8" -> "1.8"
                "1.9" -> "9"
                else -> targetCompatibility
            }

            val jvmTarget = args.jvmTarget ?: JvmTarget.DEFAULT.toString()
            if (normalizedJavaTarget != jvmTarget) {
                reportDiagnostic(
                    KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks(
                        javaTaskName = associatedJavaCompileTaskName.get(),
                        targetCompatibility = targetCompatibility,
                        kotlinTaskName = name,
                        jvmTarget = args.jvmTarget ?: "not provided explicitly, picked up default ${JvmTarget.DEFAULT}",
                        severity = severity
                    )
                )
            }
        }
    }

    private val javaSourceFiles = objectFactory.fileCollection()

    private fun javaFilesPatternFilter(patternFilterable: PatternFilterable) {
        patternFilterable.include(
            "java".fileExtensionCasePermutations().map { "**/*.$it" }
        )
    }

    @get:Incremental
    @get:InputFiles
    @get:IgnoreEmptyDirectories
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.RELATIVE)
    open val javaSources: FileCollection = objectFactory.fileCollection()
        .from(
            javaSourceFiles
                .asFileTree
                .matching(::javaFilesPatternFilter)
        )


    // override setSource to track Java and script sources as well
    override fun source(vararg sources: Any) {
        javaSourceFiles.from(sources)
        scriptSourceFiles.from(sources)
        super.source(sources)
    }

    // override source to track Java and script sources as well
    override fun setSource(vararg sources: Any) {
        javaSourceFiles.setFrom(*sources)
        scriptSourceFiles.setFrom(*sources)
        super.setSource(*sources)
    }

    /**
     * Returns the `-Xmodule-path` value when the associated `JavaCompile` task and kotlinc both compile a module, or `null`.
     * The modules stay on [classpath] too, so that class lookup order and the classpath snapshot are unchanged.
     * [freeArgs] are the free arguments passed to kotlinc, which come after the inferred ones.
     */
    internal fun inferredJavaModulePath(classpath: List<File>, freeArgs: List<String>): String? {
        if (!inferModulePath.get() || !hasJavaModuleSource.get()) return null
        // kotlinc compiles a named module only for a module-info.java among its Java sources, and applies a module path to an
        // unnamed module too
        if (javaSources.files.none { it.name == MODULE_INFO_SOURCE_FILE }) return null
        if (setsJavaPaths(freeArgs)) return null
        return inferJavaModulePath(classpath).takeIf { it.isNotEmpty() }?.joinToString(File.pathSeparator)
    }

    // jvm-specific incremental compilation features
    override fun makeIncrementalCompilationFeatures(): IncrementalCompilationFeatures {
        return super.makeIncrementalCompilationFeatures().copy(
            usePreciseJavaTracking = usePreciseJavaTracking,
        )
    }

    private fun getClasspathChanges(inputChanges: InputChanges): ClasspathChanges {
        val classpathSnapshotFiles = ClasspathSnapshotFiles(
            classpathSnapshotProperties.classpathSnapshot.files.toList(),
            taskBuildCacheableOutputDirectory.get().asFile
        )
        return when {
            !inputChanges.isIncremental -> NotAvailableForNonIncrementalRun(classpathSnapshotFiles)
            // When `inputChanges.isIncremental == true`, we want to compile incrementally. However, if the incremental state (e.g.
            // lookup caches or previous classpath snapshot) is missing, we need to compile non-incrementally. There are a few cases:
            //   1. Previous compilation happened using Kotlin daemon and with IC enabled (the usual case) => Incremental state
            //      including classpath snapshot must have been produced (we have that guarantee in `IncrementalCompilerRunner`).
            //   2. Previous compilation happened using Kotlin daemon but with IC disabled (e.g., by setting `kotlin.incremental=false`)
            //      => This run will have `inputChanges.isIncremental = false` as `isIncrementalCompilationEnabled` is a task input.
            //   3. Previous compilation happened without using Kotlin daemon (set by the user or caused by a fallback).
            //   4. Previous compilation was skipped because there were no sources to compile (see `AbstractKotlinCompile.executeImpl`).
            // In case 3 and 4, it is possible that `inputChanges.isIncremental == true` in this run and incremental state is missing.
            !classpathSnapshotFiles.shrunkPreviousClasspathSnapshotFile.exists() -> {
                NotAvailableDueToMissingClasspathSnapshot(classpathSnapshotFiles)
            }

            inputChanges.getFileChanges(classpathSnapshotProperties.classpathSnapshot).none() -> NoChanges(classpathSnapshotFiles)
            else -> ToBeComputedByIncrementalCompiler(classpathSnapshotFiles)
        }
    }
}

// So far, compiler 2.N deprecates API and language version 2.(N-3).
internal const val DEPRECATION_WINDOW = 3

internal fun KotlinVersion.kotlinDslDeprecationSeverity(
    compilerVersion: KotlinToolingVersion,
    pluginVersion: KotlinToolingVersion,
    knownDeprecations: Map<KotlinVersion, UnsupportedKotlinLanguageVersionMetadata> =
        UnsupportedKotlinLanguageVersionsMetadata.unsupportedPerVersion,
): KotlinToolingDiagnosticsSeverity? {
    val knownDeprecation = knownDeprecations[this]
    return when {
        // Unknown to this KGP, may be deprecated by a newer compiler.
        knownDeprecation == null -> if (willBeDeprecatedIfNewerCompiler(compilerVersion, pluginVersion)) KotlinToolingDiagnosticsSeverity.WARNING else null
        knownDeprecation.removalVersion != null && knownDeprecation.removalVersion <= compilerVersion -> KotlinToolingDiagnosticsSeverity.STRONG_WARNING
        knownDeprecation.deprecationVersion <= compilerVersion -> KotlinToolingDiagnosticsSeverity.WARNING
        else -> null
    }
}

internal fun firstNonDeprecatedVersion(
    compilerVersion: KotlinToolingVersion,
    pluginVersion: KotlinToolingVersion,
    knownDeprecations: Map<KotlinVersion, UnsupportedKotlinLanguageVersionMetadata> =
        UnsupportedKotlinLanguageVersionsMetadata.unsupportedPerVersion,
): KotlinVersion? = KotlinVersion.entries.firstOrNull {
    it.kotlinDslDeprecationSeverity(compilerVersion, pluginVersion, knownDeprecations) == null
}

private fun KotlinVersion.willBeDeprecatedIfNewerCompiler(
    compilerVersion: KotlinToolingVersion,
    pluginVersion: KotlinToolingVersion,
): Boolean {
    if (compilerVersion <= pluginVersion) return false
    val kotlinVersion = KotlinToolingVersion(stringValue)
    return kotlinVersion.major == compilerVersion.major && kotlinVersion.minor <= compilerVersion.minor - DEPRECATION_WINDOW
}

private const val MODULE_INFO_SOURCE_FILE = "module-info.java"
