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
import org.jetbrains.kotlin.buildtools.api.DeprecatedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.buildtools.api.arguments.enums.ExplicitApiMode as BtaExplicitApiMode
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JvmDefaultMode as BtaJvmDefaultMode
import org.jetbrains.kotlin.buildtools.api.arguments.enums.ReturnValueCheckerMode as BtaReturnValueCheckerMode
import org.jetbrains.kotlin.compilerRunner.btapi.KgpCompilationArguments
import org.jetbrains.kotlin.compilerRunner.btapi.arguments.KgpJvmCompilerArgumentsBuilder
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.KgpJvmCompilationArguments
import org.jetbrains.kotlin.compilerRunner.btapi.jvm.KgpNonBtaArguments
import org.jetbrains.kotlin.gradle.dsl.*
import org.jetbrains.kotlin.gradle.dsl.jvm.JvmTargetValidationMode
import org.jetbrains.kotlin.gradle.internal.UnsupportedKotlinLanguageVersionsMetadata
import org.jetbrains.kotlin.gradle.internal.UnsupportedKotlinLanguageVersionsMetadata.UnsupportedKotlinLanguageVersionMetadata
import org.jetbrains.kotlin.gradle.internal.tasks.allOutputFiles
import org.jetbrains.kotlin.gradle.logging.GradleErrorMessageCollector
import org.jetbrains.kotlin.gradle.logging.GradlePrintingMessageCollector
import org.jetbrains.kotlin.gradle.logging.kotlinDebug
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer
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
    ): K2JVMCompilerArguments = createJvmCompilationArguments(context).toCompilerArguments()

    override fun createKgpCompilationArguments(
        context: KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext,
    ): KgpCompilationArguments = createJvmCompilationArguments(context)

    /**
     * Creates the Kotlin/JVM [createKgpCompilationArguments] result. [createCompilerArguments] converts it to the compiler CLI arguments.
     */
    @OptIn(ExperimentalCompilerArgument::class, DeprecatedCompilerArgument::class)
    internal open fun createJvmCompilationArguments(
        context: KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext,
    ): KgpJvmCompilationArguments {
        val nonBtaArguments = KgpNonBtaArguments()
        return context.contribute(KgpJvmCompilationArguments(destinationDirectory.get().asFile)) {
            primitive { args ->
                val compilerArguments = args.compilerArguments
                nonBtaArguments.multiPlatform = multiPlatformEnabled.get()

                nonBtaArguments.pluginOptions =
                    (pluginOptions.toSingleCompilerPluginOptions() + kotlinPluginData?.orNull?.options).arguments

                javaPackagePrefix?.let { compilerArguments[JvmCompilerArguments.X_JAVA_PACKAGE_PREFIX] = it }

                if (compilerOptions.usesK2.get() && multiPlatformEnabled.get()) {
                    nonBtaArguments.fragments = multiplatformStructure.fragmentsCompilerArgs.toList()
                    nonBtaArguments.fragmentRefines = multiplatformStructure.fragmentRefinesCompilerArgs.toList()
                }

                if (reportingSettings().buildReportMode == BuildReportMode.VERBOSE) {
                    compilerArguments[CommonCompilerArguments.X_REPORT_PERF] = true
                }

                KotlinJvmCompilerOptionsHelper.fillBtaCompilerArguments(compilerOptions, compilerArguments)

                requireNotNull(compilerArguments[JvmCompilerArguments.MODULE_NAME])

                executionTimeFreeCompilerArgs?.let { compilerArguments.replaceCommandLineArguments(it) }

                compilerArguments.overrideLanguageAndApiVersionIfSetInFreeArgs()
                overrideXJvmDefaultInPresenceOfKotlinDslPlugin(compilerArguments)

                explicitApiMode.orNull?.let { mode ->
                    compilerArguments[CommonCompilerArguments.X_EXPLICIT_API] =
                        BtaExplicitApiMode.entries.single { it.stringValue == mode.toCompilerValue() }
                }
                // The disabled mode is the compiler default, so it is not set: the argument is unavailable before Kotlin 2.2.0
                returnValueCheckerMode.orNull?.takeIf { it != ReturnValueCheckerMode.Disabled }?.let { mode ->
                    compilerArguments[CommonCompilerArguments.X_RETURN_VALUE_CHECKER] =
                        BtaReturnValueCheckerMode.entries.single { it.stringValue == mode.toCompilerValue() }
                }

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

                    compilerArguments[CommonCompilerArguments.X_USE_FIR_IC] = true
                }

                nonBtaArguments.separateKmpCompilationScheme = separateKmpCompilation.get()
            }

            pluginClasspath { _ ->
                nonBtaArguments.pluginClasspaths = runSafe {
                    listOfNotNull(
                        pluginClasspath, kotlinPluginData?.orNull?.classpath
                    ).reduce(FileCollection::plus).toPathsArray().toList()
                }.orEmpty()
            }

            dependencyClasspath { args ->
                args.compilerArguments[JvmCompilerArguments.X_FRIEND_PATHS] = friendPaths.map { it.normalize().absoluteFile.toPath() }
                args.compilerArguments[JvmCompilerArguments.CLASSPATH] = runSafe {
                    libraries.toList().filter { it.exists() }
                }.orEmpty().map { it.absoluteFile.toPath() }
            }

            sources { args ->
                val sourcesFiles = sources.asFileTree.files.toList()
                val javaSourcesFiles = javaSources.files.toList()
                val scriptSourcesFiles = scriptSources.asFileTree.files.toList()

                if (multiPlatformEnabled.get()) {
                    if (compilerOptions.usesK2.get()) {
                        nonBtaArguments.fragmentSources =
                            multiplatformStructure.fragmentSourcesCompilerArgs(sourcesFiles, sourceFileFilter).toList()
                        if (separateKmpCompilation.get()) {
                            nonBtaArguments.fragmentDependencies = multiplatformStructure.fragmentDependenciesCompilerArgs.toList()
                            nonBtaArguments.fragmentFriendDependencies = multiplatformStructure.fragmentFriendsCompilerArgs.toList()
                        } else {
                            nonBtaArguments.fragmentDependencies = emptyList()
                            nonBtaArguments.fragmentFriendDependencies = emptyList()
                        }
                        if (isIncrementalCompilationEnabled() && enableUnsafeIncrementalCompilationForMultiplatform.get() && enableJvmClasspathMetadata.get()) {
                            nonBtaArguments.useMetadataOnIncrementalClasspath = true
                        }
                    } else {
                        nonBtaArguments.commonSources = commonSourceSet.asFileTree.toPathsArray().toList()
                    }
                }

                if (logger.isInfoEnabled) {
                    logger.info("Kotlin source files: ${sourcesFiles.joinToString()}")
                    logger.info("Java source files: ${javaSourcesFiles.joinToString()}")
                    logger.info("Script source files: ${scriptSourcesFiles.joinToString()}")
                    logger.info("Script file extensions: ${scriptExtensions.get().joinToString()}")
                }

                args.sources = scriptSourcesFiles + javaSourcesFiles + sourcesFiles
            }
        }.also(nonBtaArguments::recordTo)
    }

    /**
     * KT-79851: Validates the Kotlin versions (API and language) when the Kotlin DSL plugin is present to simplify resolution.
     * The check itself together with the related code generator may look overcomplicated.
     * Though, they are such to properly check in regard to a custom compiler version set via BTA.
     *
     * KT-80931: For a compiler newer than KGP, deprecations missing from the metadata are predicted.
     * Removals are left to the compiler.
     *
     * @param args Kotlin JVM compiler arguments builder used to determine API and language versions.
     */
    private fun validateKotlinVersionsInPresenceOfKotlinDslPlugin(args: KgpJvmCompilerArgumentsBuilder) {
        if (!kotlinDslPluginIsPresent.get()) return

        val pluginVersion = kotlinPluginVersion.get()
        val compilerVersion = kotlinCompilerVersion.orNull ?: pluginVersion

        val deprecatedVersions = buildList {
            // null means the default version which is always supported
            val apiVersion = args.commandLineArguments.findLastArgumentValueOrNull(API_VERSION_ARGUMENT)?.toKotlinVersionOrNull()
                ?: args.getOrDefault(CommonCompilerArguments.API_VERSION, null)
            val apiVersionSeverity = apiVersion?.kotlinDslDeprecationSeverity(compilerVersion, pluginVersion)
            if (apiVersion != null && apiVersionSeverity != null) {
                add(DeprecatedKotlinVersionKotlinDsl.VersionMetadata(apiVersion, "API", "apiVersion", apiVersionSeverity))
            }
            // null means the default version which is always supported
            val languageVersion = args.commandLineArguments.findLastArgumentValueOrNull(LANGUAGE_VERSION_ARGUMENT)?.toKotlinVersionOrNull()
                ?: args.getOrDefault(CommonCompilerArguments.LANGUAGE_VERSION, null)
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
        arguments: KgpJvmCompilerArgumentsBuilder,
    ) {
        val kotlinCompilerVersion = kotlinCompilerVersion.orNull
        val shouldSkipCheck = kotlinCompilerVersion != null &&
                kotlinCompilerVersion <= KotlinToolingVersion(2, 2, 19, null)
        val freeArgs = arguments.commandLineArguments
        if (!shouldSkipCheck && kotlinDslPluginIsPresent.get() && freeArgs.any { it.startsWith("-Xjvm-default") }) {
            val xJvmDefaultArg = freeArgs.first { it.startsWith("-Xjvm-default") }
            val xJvmDefaultArgValue = xJvmDefaultArg.substringAfter("=")

            if (arguments.getOrDefault(JvmCompilerArguments.JVM_DEFAULT, null) != null) {
                logger.info("Stable '-jvm-default' argument is configured in the presence of 'kotlin-dsl' plugin, no need to override.")
                arguments.replaceCommandLineArguments(freeArgs - xJvmDefaultArg)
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
            arguments[JvmCompilerArguments.JVM_DEFAULT] =
                BtaJvmDefaultMode.entries.single { it.stringValue == jvmDefaultArgValue.compilerArgument }
            arguments.replaceCommandLineArguments(freeArgs - xJvmDefaultArg)
        }
    }

    private val projectRootDir = project.rootDir

    override fun callCompilerAsync(
        args: K2JVMCompilerArguments,
        inputChanges: InputChanges,
        taskOutputsBackup: TaskOutputsBackup?,
    ): Unit = throw UnsupportedOperationException("Kotlin/JVM compiler should be called with the Build Tools API compilation arguments")

    override fun callCompilerAsync(
        arguments: KgpCompilationArguments,
        inputChanges: InputChanges,
        taskOutputsBackup: TaskOutputsBackup?,
    ) {
        require(arguments is KgpJvmCompilationArguments) {
            "Expected Kotlin/JVM compilation arguments, got ${arguments.javaClass.name}"
        }

        validateKotlinAndJavaHasSameTargetCompatibility(arguments.compilerArguments)
        validateKotlinVersionsInPresenceOfKotlinDslPlugin(arguments.compilerArguments)

        val gradlePrintingMessageCollector = GradlePrintingMessageCollector(
            logger,
            arguments.compilerArguments.getOrDefault(CommonToolArguments.WERROR, false),
        )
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
            arguments,
            environment,
            defaultKotlinJavaToolchain.get().buildJvm.get().javaHome,
            taskOutputsBackup
        )
        compilerRunner.errorsFiles?.let { gradleMessageCollector.flush(it) }
    }

    private fun validateKotlinAndJavaHasSameTargetCompatibility(
        arguments: KgpJvmCompilerArgumentsBuilder,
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

            val configuredJvmTarget = arguments.getOrDefault(JvmCompilerArguments.JVM_TARGET, null)?.stringValue
            val jvmTarget = configuredJvmTarget ?: JvmTarget.DEFAULT.toString()
            if (normalizedJavaTarget != jvmTarget) {
                reportDiagnostic(
                    KotlinToolingDiagnostics.InconsistentTargetCompatibilityForKotlinAndJavaTasks(
                        javaTaskName = associatedJavaCompileTaskName.get(),
                        targetCompatibility = targetCompatibility,
                        kotlinTaskName = name,
                        jvmTarget = configuredJvmTarget ?: "not provided explicitly, picked up default ${JvmTarget.DEFAULT}",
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
