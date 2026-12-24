/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.wasm.internal

import org.gradle.api.artifacts.transform.*
import org.gradle.api.file.*
import org.gradle.api.logging.Logger
import org.gradle.api.logging.Logging
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.*
import org.gradle.process.ExecOperations
import org.gradle.work.NormalizeLineEndings
import org.jetbrains.kotlin.cli.common.arguments.KotlinWasmCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.copyOf
import org.jetbrains.kotlin.compilerRunner.*
import org.jetbrains.kotlin.compilerRunner.btapi.BtaToolchain
import org.jetbrains.kotlin.compilerRunner.btapi.BuildSessionService
import org.jetbrains.kotlin.compilerRunner.btapi.BuildToolsApiCompilationWork
import org.jetbrains.kotlin.gradle.internal.ClassLoadersCachingBuildService
import org.jetbrains.kotlin.gradle.plugin.BuildFinishedListenerService
import org.jetbrains.kotlin.gradle.plugin.diagnostics.CompilerDiagnosticsProblemsReporter
import org.jetbrains.kotlin.gradle.plugin.internal.BuildIdService
import org.jetbrains.kotlin.gradle.plugin.diagnostics.UsesKotlinToolingDiagnosticsParameters
import org.jetbrains.kotlin.gradle.report.ReportingSettings
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsBinaryMode
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilerExecutionStrategy
import org.jetbrains.kotlin.gradle.tasks.normalizeJvmArgs
import org.jetbrains.kotlin.gradle.utils.defaultKotlinVersion
import org.jetbrains.kotlin.gradle.utils.getFile
import org.jetbrains.kotlin.gradle.utils.listFilesOrEmpty
import org.jetbrains.kotlin.gradle.utils.newInstance
import org.jetbrains.kotlin.gradle.utils.overrideLanguageAndApiVersionIfSetInFreeArgs
import org.jetbrains.kotlin.gradle.utils.parseKotlinVersion
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.platform.wasm.BinaryenConfig
import java.io.File
import java.nio.file.Files
import javax.inject.Inject


/**
 * Gradle Artifact Transform that converts Kotlin/Wasm KLib files into Wasm binaries.
 *
 * This transform is essential for preparing external KLib dependencies (like library files)
 * so they can be run in a WebAssembly environment. It uses the Kotlin/Wasm (IR) compiler
 * to generate the Wasm artifact from the input KLib.
 *
 * In [KotlinJsBinaryMode.PRODUCTION], it also runs Binaryen optimizations on the generated Wasm file.
 */
@CacheableTransform
internal abstract class WasmBinaryTransform : TransformAction<WasmBinaryTransform.Parameters> {
    /**
     * Parameters for the [WasmBinaryTransform].
     */
    abstract class Parameters : TransformParameters, UsesKotlinToolingDiagnosticsParameters {
        @get:Internal
        abstract val compilerOptions: Property<KotlinWasmCompilerArguments>

        @get:Internal
        abstract val currentJvmJdkToolsJar: Property<File>

        @get:Classpath
        @get:NormalizeLineEndings
        abstract val defaultCompilerClasspath: ConfigurableFileCollection

        @get:Input
        abstract val kotlinPluginVersion: Property<String>

        @get:Internal
        abstract val pathProvider: Property<String>

        @get:Internal
        abstract val projectRootFile: Property<File>

        @get:Internal
        internal abstract val projectName: Property<String>

        @get:Internal
        internal abstract val projectSessionsDir: DirectoryProperty

        @get:Internal
        abstract val buildDir: Property<File>

        @get:Input
        internal abstract val enhancedFreeCompilerArgs: ListProperty<String>

        @get:Classpath
        @get:NormalizeLineEndings
        internal abstract val classpath: ConfigurableFileCollection

        @get:Internal
        internal abstract val kotlinDaemonJvmArguments: ListProperty<String>

        @get:Internal
        internal abstract val compilerExecutionStrategy: Property<KotlinCompilerExecutionStrategy>

        @get:Internal
        internal abstract val useDaemonFallbackStrategy: Property<Boolean>

        @get:Internal
        internal abstract val nativeImageDistPath: DirectoryProperty

        @get:Internal
        internal abstract val binaryenExec: Property<String>

        @get:Input
        internal abstract val mode: Property<KotlinJsBinaryMode>

        @get:Internal
        internal abstract val runViaBuildToolsApi: Property<Boolean>

        @get:Internal
        internal abstract val classLoadersCachingService: Property<ClassLoadersCachingBuildService>

        @get:Internal
        internal abstract val buildFinishedListenerService: Property<BuildFinishedListenerService>

        @get:Internal
        internal abstract val buildIdService: Property<BuildIdService>

        @get:Internal
        internal abstract val buildSessionService: Property<BuildSessionService>

        @get:Internal
        internal abstract val warningModeIsAll: Property<Boolean>

        @get:Internal
        abstract val compilerDiagnosticsProblemsReporterFactory: Property<CompilerDiagnosticsProblemsReporter.Factory>
    }

    @get:Inject
    abstract val fs: FileSystemOperations

    @get:Inject
    abstract val archiveOperations: ArchiveOperations

    @get:Inject
    abstract val execOps: ExecOperations

    @get:InputArtifact
    @get:NormalizeLineEndings
    @get:PathSensitive(PathSensitivity.NAME_ONLY)
    abstract val inputArtifact: Provider<FileSystemLocation>

    @get:Inject
    abstract val objectFactory: ObjectFactory

    override fun transform(outputs: TransformOutputs) {
        val inputFile = inputArtifact.get().asFile

        val mode: KotlinJsBinaryMode = parameters.mode.get()
        val compilerOutputDir = when (mode) {
            KotlinJsBinaryMode.PRODUCTION -> Files.createTempDirectory("wasm-transform-").toFile()
            KotlinJsBinaryMode.DEVELOPMENT -> outputs.dir(inputFile.name.replace(".klib", "-transformed"))
        }

        val isKotlinLibrary = isKotlinLibrary(inputFile)

        if (!isKotlinLibrary) {
            fs.copy {
                it.from(archiveOperations.zipTree(inputFile))
                it.into(compilerOutputDir)
            }
            return
        }

        val workArgs = prepareWasmCompilationArgs(compilerOutputDir, inputFile)
        if (parameters.runViaBuildToolsApi.get()) {
            val btaWorkParams = objectFactory.newInstance<BuildToolsApiCompilationWork.BuildToolsApiCompilationParameters>().apply {
                buildSessionService.set(parameters.buildSessionService)
                buildIdService.set(parameters.buildIdService)
                buildFinishedListenerService.set(parameters.buildFinishedListenerService)
                classLoadersCachingService.set(parameters.classLoadersCachingService)
                compilerWorkArguments.set(workArgs)
                compilerDiagnosticsProblemsReporterFactory.set(parameters.compilerDiagnosticsProblemsReporterFactory)
                warningModeIsAll.set(parameters.warningModeIsAll)
            }
            object : BuildToolsApiCompilationWork(fs, objectFactory) {
                override fun getParameters(): BuildToolsApiCompilationParameters = btaWorkParams
            }.execute()
        } else {
            GradleKotlinCompilerWork(
                workArgs,
                parameters
            ).run()
        }

        if (mode == KotlinJsBinaryMode.DEVELOPMENT) return
        val binaryenOutputDirectory = Files.createTempDirectory("wasm-transform-binaryen").toFile()

        val inputFileBinaryen = compilerOutputDir.listFilesOrEmpty().first { it.extension == "wasm" }
        execOps.exec {
            it.executable = parameters.binaryenExec.get()
            it.workingDir = binaryenOutputDirectory
            it.args = binaryenArgs(inputFileBinaryen, binaryenOutputDirectory)
        }

        val transformOutputDirectory = outputs.dir(inputFile.name.replace(".klib", "-transformed"))

        fs.copy {
            it.from(compilerOutputDir)
            it.into(transformOutputDirectory)
            it.include("*.mjs", "*.js", "*.js.map")
        }

        fs.copy {
            it.from(binaryenOutputDirectory)
            it.into(transformOutputDirectory)
            it.include("*.wasm")
        }
    }

    private fun binaryenArgs(
        inputFileBinaryen: File,
        binaryenOutputDirectory: File,
    ): MutableList<String> {
        val newArgs = mutableListOf<String>()
        newArgs.addAll(BinaryenConfig.binaryenMultimoduleArgs)
        newArgs.add(inputFileBinaryen.absolutePath)
        newArgs.add("-o")
        val outputFile = binaryenOutputDirectory.resolve(inputFileBinaryen.name)
        newArgs.add(outputFile.absolutePath)
        return newArgs
    }

    private fun prepareWasmCompilationArgs(
        compilerOutputDir: File,
        inputFile: File,
    ): GradleKotlinCompilerWorkArguments {
        val args = parameters.compilerOptions.get().copyOf()
        args.apply {
            this.outputDir = compilerOutputDir.absolutePath
            moduleName = inputFile.nameWithoutExtension
            includes = inputFile.absolutePath
            libraries = parameters.classpath.files
                .filter { isKotlinLibrary(it) }
                .joinToString(File.pathSeparator) { it.absolutePath }
        }

        args.freeArgs += parameters.enhancedFreeCompilerArgs.get()
        args.overrideLanguageAndApiVersionIfSetInFreeArgs()

        val normalizedKotlinDaemonJvmArguments = parameters.kotlinDaemonJvmArguments.map {
            normalizeJvmArgs(it)
        }

        val workArgs = GradleKotlinCompilerWorkArguments(
            projectFiles = ProjectFilesForCompilation(
                parameters.projectRootFile.get(),
                GradleCompilerRunner.getOrCreateClientFlagFile(LOGGER, parameters.projectName.get()),
                GradleCompilerRunner.getOrCreateSessionFlagFile(LOGGER, parameters.projectSessionsDir.getFile()),
                parameters.buildDir.get(),
            ),
            compilerFullClasspath = (parameters.defaultCompilerClasspath.files + parameters.currentJvmJdkToolsJar.orNull).filterNotNull(),
            compilerClassName = KotlinCompilerClass.WASM,
            compilerArgs = ArgumentUtils.convertArgumentsToStringList(args).toTypedArray(),
            isVerbose = false,
            incrementalCompilationEnvironment = null,
            incrementalModuleInfo = null,
            outputFiles = emptyList(),
            taskPath = parameters.pathProvider.get(),
            reportingSettings = ReportingSettings(),
            icEventReport = false,
            kotlinScriptExtensions = emptyArray(),
            allWarningsAsErrors = false,
            compilerExecutionSettings = CompilerExecutionSettings(
                normalizedKotlinDaemonJvmArguments.orNull,
                parameters.compilerExecutionStrategy.get(),
                parameters.useDaemonFallbackStrategy.get(),
                generateCompilerRefIndex = false,
                nativeImageDistPath = parameters.nativeImageDistPath.asFile.orNull,
            ),
            errorsFiles = null,
            kotlinPluginVersion = parameters.kotlinPluginVersion.get(),
            // no need to log warnings in MessageCollector here, it will be logged by compiler
            kotlinLanguageVersion = args.languageVersion?.let(::parseKotlinVersion) ?: defaultKotlinVersion,
            compilerArgumentsLogLevel = KotlinCompilerArgumentsLogLevel.DEFAULT,
            btaToolchain = BtaToolchain.WASM_LINKING,
        )
        return workArgs
    }

    private fun isKotlinLibrary(file: File): Boolean {
        return KlibLoader { libraryPaths(file.absolutePath) }.load().librariesStdlibFirst.isNotEmpty()
    }

    private companion object {
        private val LOGGER: Logger = Logging.getLogger(WasmBinaryTransform::class.java)
    }
}

/**
 * A no-op version of [WasmBinaryTransform] that can be used when transformation is not needed
 * or when the input is already in the expected format.
 */
internal abstract class NoOpWasmBinaryTransform : TransformAction<TransformParameters.None> {

    override fun transform(p0: TransformOutputs) {
    }
}
