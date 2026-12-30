/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.cli.pipeline.jvm

import com.intellij.openapi.vfs.*
import org.jetbrains.kotlin.backend.jvm.JvmIrCodegenFactory
import org.jetbrains.kotlin.cli.common.buildFile
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.common.moduleChunk
import org.jetbrains.kotlin.cli.jvm.compiler.createConfigurationForModule
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors
import org.jetbrains.kotlin.cli.pipeline.PipelinePhase
import org.jetbrains.kotlin.codegen.ClassBuilderFactories
import org.jetbrains.kotlin.codegen.ClassBuilderFactory
import org.jetbrains.kotlin.codegen.JvmBackendClassResolver
import org.jetbrains.kotlin.codegen.state.GenerationState
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.fir.backend.jvm.FirJvmBackendClassResolver
import org.jetbrains.kotlin.fir.backend.jvm.FirJvmBackendExtension
import org.jetbrains.kotlin.fir.backend.utils.extractFirDeclarations
import org.jetbrains.kotlin.ir.declarations.copyAttributes
import org.jetbrains.kotlin.ir.declarations.impl.IrModuleFragmentImpl
import org.jetbrains.kotlin.load.kotlin.VirtualFileFinder
import org.jetbrains.kotlin.modules.Module
import org.jetbrains.kotlin.modules.TargetId
import org.jetbrains.kotlin.progress.ProgressIndicatorAndCompilationCanceledStatus
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.util.PhaseType
import org.jetbrains.kotlin.util.tryMeasurePhaseTime
import java.io.File
import java.nio.file.InvalidPathException
import java.nio.file.Path
import java.nio.file.Paths

object JvmLoweringsPipelinePhase : PipelinePhase<JvmFir2IrPipelineArtifact, JvmLoweredIrPipelineArtifact>(
    name = JvmLoweringsPipelinePhase::class.java.name,
    postActions = setOf(CheckCompilationErrors.CheckDiagnosticCollector)
) {
    override fun executePhase(input: JvmFir2IrPipelineArtifact): JvmLoweredIrPipelineArtifact {
        (val fir2IrResult = result, val configuration, val environmentFactory, val allSourceFiles = sourceFiles, val mainClassFqName) = input
        val diagnosticsCollector = configuration.diagnosticsCollector
        // the inliner reads the class files of the libraries
        val virtualFileFinder = environmentFactory.classpathEnvironment.kotlinClassFinderFactory.createProjectLibrariesFinder()
        val classResolver = FirJvmBackendClassResolver(fir2IrResult.components)
        val jvmBackendExtension = FirJvmBackendExtension(
            fir2IrResult.components,
            fir2IrResult.irActualizedResult?.actualizedExpectDeclarations?.extractFirDeclarations()
        )
        val baseBackendInput = with(fir2IrResult) {
            JvmIrCodegenFactory.BackendInput(
                irModuleFragment, irBuiltIns,
                debuggerExtensions = null, jvmBackendExtension, pluginContext
            )
        }

        val codegenFactory = JvmIrCodegenFactory(configuration)

        val chunk = configuration.moduleChunk!!.modules
        val codegenInputs = ArrayList<JvmIrCodegenFactory.CodegenInput>(chunk.size)

        val buildFile = configuration.buildFile
        for (module in chunk) {
            val configurationForModule = when {
                chunk.size == 1 -> configuration
                else -> configuration.createConfigurationForModule(module, buildFile)
            }

            ProgressIndicatorAndCompilationCanceledStatus.checkCanceled()
            val backendInput = when {
                chunk.size == 1 -> baseBackendInput

                !configurationForModule.parseTreeKind.isPsi -> {
                    val moduleSourcePaths = module.getSourcePaths(buildFile)
                    val wholeModule = baseBackendInput.irModuleFragment
                    val moduleCopy = IrModuleFragmentImpl(wholeModule.descriptor)
                    moduleCopy.copyAttributes(wholeModule)
                    wholeModule.files.filterTo(moduleCopy.files) { file ->
                        val path = file.fileEntry.name.toNormalizedPathOrNull()
                        path != null && generateSequence(path, Path::getParent).any(moduleSourcePaths::contains)
                    }
                    baseBackendInput.copy(irModuleFragment = moduleCopy)
                }

                else -> {
                    val localFileSystem = VirtualFileManager.getInstance().getFileSystem(StandardFileSystems.FILE_PROTOCOL)
                    val sourceFiles = module.getSourceFiles(allSourceFiles.asKtFilesList(), localFileSystem, buildFile)
                    codegenFactory.getModuleChunkBackendInput(baseBackendInput, sourceFiles)
                }
            }

            codegenInputs += runLowerings(
                virtualFileFinder, configurationForModule, module, codegenFactory, backendInput, diagnosticsCollector, classResolver,
            )
        }

        return JvmLoweredIrPipelineArtifact(configuration, environmentFactory, mainClassFqName, codegenInputs, input.sourceFiles)
    }

    private fun runLowerings(
        virtualFileFinder: VirtualFileFinder,
        configuration: CompilerConfiguration,
        module: Module?,
        codegenFactory: JvmIrCodegenFactory,
        backendInput: JvmIrCodegenFactory.BackendInput,
        diagnosticsReporter: BaseDiagnosticsCollector,
        backendClassResolver: JvmBackendClassResolver,
    ): JvmIrCodegenFactory.CodegenInput {
        val state = GenerationState(
            virtualFileFinder,
            configuration,
            builderFactory = configuration.get(customClassBuilderFactory, ClassBuilderFactories.BINARIES),
            targetId = module?.let(::TargetId),
            moduleName = module?.getModuleName() ?: configuration.moduleName ?: error("No module name specified"),
            diagnosticReporter = diagnosticsReporter,
            jvmBackendClassResolver = backendClassResolver,
        )

        ProgressIndicatorAndCompilationCanceledStatus.checkCanceled()

        return configuration.perfManager.tryMeasurePhaseTime(PhaseType.IrLowering) {
            codegenFactory.invokeLowerings(state, backendInput)
        }
    }

    private fun Module.getSourceFiles(
        allSourceFiles: List<KtFile>,
        localFileSystem: VirtualFileSystem?,
        buildFile: File?,
    ): List<KtFile> {
        assert(buildFile != null) { "Compiling multiple modules, but build file is null" }
        val [moduleSourceDirs, moduleSourceFiles] =
            JvmConfigurationUpdater.getBuildFiles(buildFile, getSourceFiles())
                .mapNotNull { localFileSystem!!.findFileByPath(it.absolutePath) }
                .partition(VirtualFile::isDirectory)

        return allSourceFiles.filter { file ->
            val virtualFile = file.virtualFile
            virtualFile in moduleSourceFiles || moduleSourceDirs.any { dir ->
                VfsUtilCore.isAncestor(dir, virtualFile, true)
            }
        }
    }

    /** The source files and directories of this module; a file belongs to the module if it or one of its parents is among them. */
    private fun Module.getSourcePaths(buildFile: File?): Set<Path> {
        assert(buildFile != null) { "Compiling multiple modules, but build file is null" }
        return JvmConfigurationUpdater.getBuildFiles(buildFile, getSourceFiles())
            .mapTo(HashSet()) { it.toPath().toAbsolutePath().normalize() }
    }

    private fun String.toNormalizedPathOrNull(): Path? =
        try {
            Paths.get(this).toAbsolutePath().normalize()
        } catch (_: InvalidPathException) {
            null
        }

    val customClassBuilderFactory = CompilerConfigurationKey.create<ClassBuilderFactory>("customClassBuilderFactory")
}
