/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.test.frontend.fir

import org.jetbrains.kotlin.cli.hasMessageCollectorErrors
import org.jetbrains.kotlin.cli.pipeline.CheckCompilationErrors.CheckDiagnosticCollector
import org.jetbrains.kotlin.cli.pipeline.ConfigurationPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.FrontendFilesForPluginsGenerationPipelinePhase
import org.jetbrains.kotlin.cli.pipeline.FrontendPipelineArtifact
import org.jetbrains.kotlin.cli.pipeline.PipelinePhase
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.moduleData
import org.jetbrains.kotlin.fir.pipeline.SingleModuleFrontendOutput
import org.jetbrains.kotlin.test.cli.CliDirectives.CHECK_COMPILER_OUTPUT
import org.jetbrains.kotlin.test.model.FrontendFacade
import org.jetbrains.kotlin.test.model.FrontendKinds
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.*
import org.jetbrains.kotlin.test.testInfraError
import org.jetbrains.kotlin.utils.FileUtilKt

abstract class FirCliFacade<Phase, OutputPipelineArtifact>(
    testServices: TestServices,
    private val phase: Phase,
) : FrontendFacade<FirOutputArtifact>(testServices, FrontendKinds.FIR)
        where OutputPipelineArtifact : FrontendPipelineArtifact,
              Phase : PipelinePhase<ConfigurationPipelineArtifact, OutputPipelineArtifact> {

    override val additionalServices: List<ServiceRegistrationData>
        get() = listOf(cliBasedFacadesMarkerRegistrationData)

    override fun shouldTransform(module: TestModule): Boolean {
        return shouldRunFirFrontendFacade(module, testServices)
    }

    override fun analyze(module: TestModule): FirOutputArtifact? {
        val configuration = testServices.compilerConfigurationProvider.getCompilerConfiguration(module)
        val input = ConfigurationPipelineArtifact(
            configuration = configuration,
            rootDisposable = testServices.compilerConfigurationProvider.testRootDisposable,
        )

        var output = phase.executePhase(input)
            ?: return processErrorFromCliPhase(configuration, testServices)

        output = FrontendFilesForPluginsGenerationPipelinePhase<OutputPipelineArtifact>().executePhase(output)

        val firOutputs = output.frontendOutput.outputs
        val testFirOutputs = getPartsForDependsOnModules(module, firOutputs)
        return FirCliBasedOutputArtifact(output, testFirOutputs)
    }

    open fun getPartsForDependsOnModules(
        module: TestModule,
        firOutputs: List<SingleModuleFrontendOutput>,
    ): List<FirOutputPartForDependsOnModule> {
        val modulesFromTheSameStructure = module.transitiveDependsOnDependencies(includeSelf = true, reverseOrder = true)
            .associateBy { "<${it.name}>" }
        return firOutputs.map {
            val correspondingModule = modulesFromTheSameStructure.getValue(it.session.moduleData.name.asString())
            it.toTestOutputPart(correspondingModule, testServices)
        }
    }

    companion object {
        fun shouldRunFirFrontendFacade(
            module: TestModule,
            testServices: TestServices,
        ): Boolean {
            val shouldRunAnalysis = testServices.defaultsProvider.frontendKind == FrontendKinds.FIR

            if (!shouldRunAnalysis) {
                return false
            }

            return if (module.languageVersionSettings.supportsFeature(MultiPlatformProjects)) {
                module.isLeafModuleInMppGraph(testServices)
            } else {
                true
            }
        }
    }
}

class FirCliBasedOutputArtifact<A : FrontendPipelineArtifact>(
    val cliArtifact: A,
    partsForDependsOnModules: List<FirOutputPartForDependsOnModule>,
) : FirOutputArtifact(partsForDependsOnModules) {
    override val allFirFiles: Collection<FirFile>
        get() = cliArtifact.frontendOutput.outputs.flatMap { it.fir }
}

fun SingleModuleFrontendOutput.toTestOutputPart(
    correspondingModule: TestModule,
    testServices: TestServices,
): FirOutputPartForDependsOnModule {
    val testFilePerFirFile = correspondingModule.files.mapNotNull { testFile ->
        val firFile = fir.firstOrNull { firFile ->
            val path = testServices.sourceFileProvider.getOrCreateRealFileForSourceFile(testFile).canonicalPath
            val normalizedPath = FileUtilKt.toSystemIndependentName(path)
            normalizedPath == firFile.sourceFile?.path
        } ?: return@mapNotNull null
        testFile to firFile
    }
    return FirOutputPartForDependsOnModule(
        module = correspondingModule,
        session = session,
        scopeSession = scopeSession,
        firAnalyzerFacade = null,
        firFilesByTestFile = testFilePerFirFile.toMap()
    )
}

fun processErrorFromCliPhase(configuration: CompilerConfiguration, testServices: TestServices): Nothing? {
    CheckDiagnosticCollector.reportToMessageCollector(configuration)
    if (configuration.hasMessageCollectorErrors()) {
        if (CHECK_COMPILER_OUTPUT in testServices.moduleStructure.allDirectives) {
            // errors from message collector would be checked separately
            return null
        }
    } else testInfraError("CLI phase returned null and there are no errors in the message collector")
    error("CLI phase returned null. See errors in the message collector")
}
