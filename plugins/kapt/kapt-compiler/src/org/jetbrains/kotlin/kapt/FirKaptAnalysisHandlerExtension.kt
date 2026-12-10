/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt

import com.intellij.core.CoreJavaFileManager
import com.intellij.openapi.Disposable
import com.intellij.openapi.components.service
import com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.cli.common.*
import org.jetbrains.kotlin.cli.common.fir.FirDiagnosticsCompilerResultsReporter
import org.jetbrains.kotlin.cli.common.messages.OutputMessageUtil
import org.jetbrains.kotlin.cli.common.modules.ModuleChunk
import org.jetbrains.kotlin.cli.common.output.writeAll
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCliJavaFileManagerImpl
import org.jetbrains.kotlin.cli.jvm.config.JavaSourceRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmClasspathRoot
import org.jetbrains.kotlin.cli.jvm.config.JvmModulePathRoot
import org.jetbrains.kotlin.cli.pipeline.jvm.JvmFrontendPipelineArtifact
import org.jetbrains.kotlin.cli.registerExtensionStorage
import org.jetbrains.kotlin.cli.reportOutput
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.fir.builder.FirSyntaxErrors
import org.jetbrains.kotlin.fir.extensions.FirAnalysisHandlerExtension
import org.jetbrains.kotlin.kapt.base.*
import org.jetbrains.kotlin.kapt.base.util.KaptBaseError
import org.jetbrains.kotlin.kapt.base.util.KaptLogger
import org.jetbrains.kotlin.kapt.base.util.info
import org.jetbrains.kotlin.kapt.base.util.runMemoryLeakDetection
import org.jetbrains.kotlin.kapt.classfile.ClassfileModel
import org.jetbrains.kotlin.kapt.classfile.runClassfileAnnotationProcessing
import org.jetbrains.kotlin.kapt.stubs.KaptLineMappingCollector
import org.jetbrains.kotlin.kapt.stubs.KaptStubConverter
import org.jetbrains.kotlin.kapt.stubs.KaptStubConverter.KaptStub
import org.jetbrains.kotlin.kapt.util.CompilerConfigurationBackedKaptLogger
import org.jetbrains.kotlin.kapt3.diagnostic.KaptError
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinder
import java.io.File
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * This extension implements K2 kapt by invoking the compiler in the "skip bodies" / suppress-errors mode, and translating the resulting
 * in-memory class files to Java sources, correcting error types.
 */
open class FirKaptAnalysisHandlerExtension(
    private val kaptLogger: CompilerConfigurationBackedKaptLogger? = null,
) : FirAnalysisHandlerExtension() {
    lateinit var logger: CompilerConfigurationBackedKaptLogger
    lateinit var options: KaptOptions

    override fun isApplicable(configuration: CompilerConfiguration): Boolean {
        return configuration[KAPT_OPTIONS] != null && !configuration.skipBodies
    }

    override fun doAnalysis(configuration: CompilerConfiguration): Boolean {
        val optionsBuilder = configuration[KAPT_OPTIONS]!!
        logger = kaptLogger ?: CompilerConfigurationBackedKaptLogger(
            KaptFlag.VERBOSE in optionsBuilder.flags,
            KaptFlag.INFO_AS_WARNINGS in optionsBuilder.flags,
            configuration,
        )

        optionsBuilder.apply {
            val contentRoots = configuration.contentRoots
            compileClasspath.addAll(contentRoots.filterIsInstance<JvmClasspathRoot>().map { it.file })
            compileClasspath.addAll(contentRoots.filterIsInstance<JvmModulePathRoot>().map { it.file })
            javaSourceRoots.addAll(contentRoots.filterIsInstance<JavaSourceRoot>().map { it.file })
            classesOutputDir = classesOutputDir ?: configuration.outputDirectory
        }

        optionsBuilder.checkOptions(logger, configuration)?.let { return it }

        options = optionsBuilder.build()
        if (options[KaptFlag.VERBOSE]) {
            logger.info(options.logString())
        }

        // With the flag, processors run over the compiled classes: no Java stubs are written and javac doesn't run.
        val classfileApt = options[KaptFlag.CLASSFILE_APT] && options.mode == AptMode.STUBS_AND_APT

        if (options.mode.generateStubs) {
            val updatedConfiguration = configuration.copy().apply {
                skipBodies = true

                /*
                 * Later the KAPT pipeline registers extensions once again, so the extensions storage
                 * should be reset. Otherwise the extensions would be duplicated.
                 */
                @OptIn(CompilerConfiguration.Internals::class)
                registerExtensionStorage()
            }
            val disposable = Disposer.newDisposable("K2KaptSession.project")
            try {
                contextForStubGeneration(disposable, updatedConfiguration)?.use {
                    if (classfileApt) return processClassfiles(it)
                    generateKotlinSourceStubs(it)
                }
            } finally {
                disposeRootInWriteAction(disposable)
            }
        }

        if (!options.mode.runAnnotationProcessing || classfileApt) return true

        createProcessorLoader().use { processorLoader ->
            val processors = processorLoader.loadProcessors()
            if (processors.processors.isEmpty()) return true

            val kaptContext = KaptContext(options, false, logger)

            fun handleKaptError(error: KaptError): Boolean {
                val cause = error.cause

                if (cause != null) {
                    kaptContext.logger.exception(cause)
                }

                return false
            }

            try {
                runAnnotationProcessing(kaptContext, processors)
            } catch (error: KaptBaseError) {
                val kind = when (error.kind) {
                    KaptBaseError.Kind.EXCEPTION -> KaptError.Kind.EXCEPTION
                    KaptBaseError.Kind.ERROR_RAISED -> KaptError.Kind.ERROR_RAISED
                }

                val cause = error.cause
                return handleKaptError(if (cause != null) KaptError(kind, cause) else KaptError(kind))
            } catch (error: KaptError) {
                return handleKaptError(error)
            } catch (thr: Throwable) {
                kaptContext.logger.exception(thr)
                return false
            } finally {
                kaptContext.close()
            }
        }

        return true
    }

    private fun runAnnotationProcessing(kaptContext: KaptContext, processors: LoadedProcessors) {
        if (!options.mode.runAnnotationProcessing) return

        val javaSourceFiles = options.collectJavaSourceFiles(kaptContext.sourcesToReprocess)
        logger.info { "Java source files: " + javaSourceFiles.joinToString { it.normalize().absolutePath } }

        val [annotationProcessingTime] = measureTimeMillis {
            kaptContext.doAnnotationProcessing(javaSourceFiles, processors.processors)
        }

        logger.info { "Annotation processing took $annotationProcessingTime ms" }

        runMemoryLeakDetection(options, processors, logger)
    }

    private fun contextForStubGeneration(disposable: Disposable, configuration: CompilerConfiguration): KaptContextForStubGeneration? {
        configuration.moduleChunk = ModuleChunk(configuration.modules)

        return compileForStubGeneration(
            disposable,
            configuration,
            options,
            logger,
            withJdk = false,
            onFrontendOutput = ::checkForSyntaxErrorsAndReport,
        )
    }

    private fun checkForSyntaxErrorsAndReport(frontendOutput: JvmFrontendPipelineArtifact): Boolean {
        var reported = false
        FirDiagnosticsCompilerResultsReporter.reportByFile(frontendOutput.configuration.diagnosticsCollector) { diagnostic, location ->
            if (diagnostic.factory == FirSyntaxErrors.SYNTAX) {
                FirDiagnosticsCompilerResultsReporter.reportDiagnosticToConfiguration(
                    diagnostic, location, logger.configuration, frontendOutput.configuration.renderDiagnosticInternalName
                )
                reported = true
            }
        }
        return reported
    }

    private fun generateKotlinSourceStubs(kaptContext: KaptContextForStubGeneration) {
        val converter = KaptStubConverter.create(kaptContext, generateNonExistentClass = true)

        val [stubGenerationTime, kaptStubs] = measureTimeMillis {
            converter.convert()
        }

        logger.info { "Java stub generation took $stubGenerationTime ms" }
        logger.info {
            "Stubs for Kotlin classes: " + kaptStubs.joinToString { it.sourceFileName() }
        }

        val [saveStubsTime] = measureTimeMillis { saveStubs(kaptContext, kaptStubs) }
        logger.info { "Java stub saving took $saveStubsTime ms" }

        val [saveIncrementalDataTime] = measureTimeMillis { saveIncrementalData(kaptContext) }
        logger.info { "Incremental data saving took $saveIncrementalDataTime ms" }
    }

    private fun processClassfiles(kaptContext: KaptContextForStubGeneration): Boolean {
        saveIncrementalData(kaptContext)

        createProcessorLoader().use { processorLoader ->
            val processors = processorLoader.loadProcessors()
            if (processors.processors.isEmpty()) return true

            val [processingTime] = measureTimeMillis {
                try {
                    // Library and JDK classes come from the compiler.
                    val project = kaptContext.project
                    val model = ClassfileModel(
                        kaptContext.compiledClassByName,
                        VirtualFileFinder.getInstance(project),
                        project.service<CoreJavaFileManager>() as KotlinCliJavaFileManagerImpl,
                    )
                    val lineMappings = KaptLineMappingCollector(kaptContext).takeIf { options[KaptFlag.MAP_DIAGNOSTIC_LOCATIONS] }
                    runClassfileAnnotationProcessing(
                        processors.processors, model, options, logger,
                    ) { node -> lineMappings?.getSourceLocation(node) }
                } catch (error: KaptBaseError) {
                    error.cause?.let(logger::exception)
                    return false
                } catch (thr: Throwable) {
                    logger.exception(thr)
                    return false
                }
            }
            logger.info { "Class file annotation processing took $processingTime ms" }

            runMemoryLeakDetection(options, processors, logger)
        }
        return true
    }

    protected open fun saveStubs(
        kaptContext: KaptContextForStubGeneration,
        stubs: List<KaptStub>,
    ) {
        val reportOutputFiles = kaptContext.configuration.reportOutputFiles
        val outputFiles = if (reportOutputFiles) kaptContext.classFileFactory.asList().associateBy {
            it.relativePath.substringBeforeLast(".class", missingDelimiterValue = "")
        } else null

        val sourceFiles = mutableListOf<String>()

        val packagePaths = HashMap<String, String>()
        val packageDirs = HashMap<String, File>()

        if (options.stubWriterThreads > 1 && options.stubGenerationScheme != StubGenerationScheme.DIRECT) {
            logger.warn(
                "Stub writer threads (${options.stubWriterThreads}) have no effect with the " +
                        "'${options.stubGenerationScheme.stringValue}' stub generation scheme, stubs are written sequentially. " +
                        "Use the '${StubGenerationScheme.DIRECT.stringValue}' scheme to write stubs in parallel."
            )
        }
        val pendingWrites =
            if (options.stubWriterThreads > 1 && options.stubGenerationScheme == StubGenerationScheme.DIRECT)
                ArrayList<PendingStubWrite>(stubs.size)
            else null

        for (kaptStub in stubs) {
            val className = kaptStub.simpleClassName()
            val packageName = kaptStub.packageName()

            val packagePath = packagePaths.getOrPut(packageName) { packageName.replace('.', '/') }
            val classFilePathWithoutExtension = if (packageName.isEmpty()) className else "$packagePath/$className"

            val packageDir = packageDirs.getOrPut(packageName) {
                val dir = if (packageName.isEmpty()) options.stubsOutputDir else File(options.stubsOutputDir, packagePath)
                dir.mkdirs()
                dir
            }

            val sourceFile = File(packageDir, "$className.java")

            sourceFiles += classFilePathWithoutExtension

            fun reportStubsOutputForIC(generatedFile: File) {
                if (!reportOutputFiles) return
                if (classFilePathWithoutExtension == "error/NonExistentClass") return
                val sourceFiles = (outputFiles?.get(classFilePathWithoutExtension)
                    ?: error("The `outputFiles` map is not properly initialized (key = $classFilePathWithoutExtension)")).sourceFiles
                kaptContext.configuration.fileMappingTracker?.recordSourceFilesToOutputFileMapping(sourceFiles, generatedFile)
                logger.configuration.reportOutput(OutputMessageUtil.formatOutputMessage(sourceFiles, generatedFile))
            }

            reportStubsOutputForIC(sourceFile)
            if (pendingWrites != null) {
                val metadata = kaptStub.metadataToWrite(forSource = sourceFile)
                metadata?.let { reportStubsOutputForIC(it.first) }
                pendingWrites += PendingStubWrite(sourceFile, kaptStub.getText(kaptContext.context), metadata)
            } else {
                sourceFile.writeText(kaptStub.getText(kaptContext.context))

                kaptStub.writeMetadataIfNeeded(forSource = sourceFile, ::reportStubsOutputForIC)
            }
        }

        if (pendingWrites != null) {
            val [writeTime, usedThreads] = measureTimeMillis { writeStubsInParallel(pendingWrites, options.stubWriterThreads) }
            if (usedThreads > 1) {
                logger.info { "Parallel stub file writing took $writeTime ms on $usedThreads threads" }
            } else {
                logger.info { "Stub file writing took $writeTime ms (fewer than $MIN_STUBS_FOR_PARALLEL_WRITES stubs, written sequentially)" }
            }
        }

        logger.info { "Source files: ${sourceFiles}" }
    }

    private class PendingStubWrite(val sourceFile: File, val text: String, val metadata: Pair<File, ByteArray>?) {
        fun write() {
            sourceFile.writeText(text)
            metadata?.let { it.first.writeBytes(it.second) }
        }
    }

    // Returns 1 when writes stay on the caller thread; otherwise the worker count.
    private fun writeStubsInParallel(writes: List<PendingStubWrite>, requestedThreads: Int): Int {
        val threadCount = if (writes.size < MIN_STUBS_FOR_PARALLEL_WRITES) 1 else minOf(requestedThreads, writes.size)
        if (threadCount <= 1) {
            for (stub in writes) {
                stub.write()
            }
            return 1
        }

        val threadIndex = AtomicInteger()
        val executor = Executors.newFixedThreadPool(threadCount) { runnable ->
            Thread(runnable, "kapt-stub-writer-${threadIndex.incrementAndGet()}").apply { isDaemon = true }
        }
        try {
            // Contiguous ranges keep package-clustered stubs in distinct directories.
            // Strided ranges tend to make all workers contend for the same directory.
            val futures = (0 until threadCount).map { index ->
                val from = (writes.size.toLong() * index / threadCount).toInt()
                val to = (writes.size.toLong() * (index + 1) / threadCount).toInt()
                executor.submit {
                    for (i in from until to) {
                        writes[i].write()
                    }
                }
            }
            var failure: Throwable? = null
            for (future in futures) {
                try {
                    future.get()
                } catch (e: InterruptedException) {
                    // Restore the flag the throw cleared, so callers up the stack can still see the interruption.
                    // The `finally` below shuts the pool down, which interrupts the writers that are still running.
                    Thread.currentThread().interrupt()
                    throw e
                } catch (e: ExecutionException) {
                    val cause = e.cause ?: e
                    val firstFailure = failure
                    if (firstFailure == null)
                        failure = cause
                    else
                        firstFailure.addSuppressed(cause)
                }
            }
            failure?.let { throw it }
        } finally {
            executor.shutdownNow()
        }
        return threadCount
    }

    protected open fun saveIncrementalData(kaptContext: KaptContextForStubGeneration) {
        val incrementalDataOutputDir = options.incrementalDataOutputDir ?: return

        val reportOutputFiles = kaptContext.configuration.reportOutputFiles
        kaptContext.classFileFactory.writeAll(incrementalDataOutputDir) { outputInfo, output ->
            kaptContext.configuration.fileMappingTracker?.let {
                when (outputInfo.generatedForCompilerPlugin) {
                    false -> it.recordSourceFilesToOutputFileMapping(
                        outputInfo.sourceFiles,
                        output
                    )

                    true -> it.recordOutputFileGeneratedForPlugin(output)
                }
            }
            if (reportOutputFiles) {
                logger.configuration.reportOutput(OutputMessageUtil.formatOutputMessage(outputInfo.sourceFiles, output))
            }
        }
    }

    protected open fun createProcessorLoader(): ProcessorLoader =
        ProcessorLoaderImpl(options, logger)

    private fun KaptOptions.Builder.checkOptions(logger: KaptLogger, configuration: CompilerConfiguration): Boolean? {
        if (classesOutputDir == null && configuration.outputJar != null) {
            logger.error("Kapt does not support specifying JAR file outputs. Please specify the classes output directory explicitly.")
            return false
        }

        if (processingClasspath.isEmpty()) {
            // Skip annotation processing if no annotation processors were provided
            logger.info("No annotation processors provided. Skip KAPT processing.")
            return true
        }

        if (KaptFlag.INCREMENTAL_APT in flags) {
            if (incrementalCache == null) {
                logger.warn(
                    "Incremental annotation processing is enabled, but no incremental cache was provided, this will lead to a full rebuild, " +
                            "which clears the generated sources and classes output directories."
                )
            }
            if (compiledSources.isEmpty()) {
                logger.warn(
                    "Incremental annotation processing is enabled, but no compiled sources directories were provided, " +
                            "this will lead to a full rebuild on every run, which clears the generated sources and classes output directories."
                )
            }
        }

        if (usedDefaultDetectMemoryLeaks) {
            logger.warn(
                "The 'default' value for 'detectMemoryLeaks' is deprecated. " +
                        "Use 'standard' instead."
            )
        }

        if (sourcesOutputDir == null || classesOutputDir == null || stubsOutputDir == null) {
            val nonExistentOptionName = when {
                sourcesOutputDir == null -> "Sources output directory"
                classesOutputDir == null -> "Classes output directory"
                else -> "Stubs output directory"
            }
            val moduleName = configuration.moduleName ?: configuration.modules.joinToString()
            logger.warn("$nonExistentOptionName is not specified for $moduleName, skipping annotation processing")
            return false
        }

        if (!Kapt.checkJavacComponentsAccess(logger)) {
            return false
        }

        return null
    }

    private inline fun <T> measureTimeMillis(block: () -> T): Pair<Long, T> {
        val start = System.currentTimeMillis()
        val result = block()
        return Pair(System.currentTimeMillis() - start, result)
    }

    private companion object {
        // Tiny batches are faster on the caller thread than through the writer pool.
        private const val MIN_STUBS_FOR_PARALLEL_WRITES = 16
    }
}
