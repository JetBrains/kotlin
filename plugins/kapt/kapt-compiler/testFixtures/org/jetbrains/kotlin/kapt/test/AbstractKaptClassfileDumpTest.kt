/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.kapt.test

import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.common.fir.FirDiagnosticsCompilerResultsReporter
import org.jetbrains.kotlin.cli.common.messages.MessageCollectorImpl
import org.jetbrains.kotlin.cli.create
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.skipBodies
import org.jetbrains.kotlin.fir.extensions.FirAnalysisHandlerExtension
import org.jetbrains.kotlin.kapt.FirKaptAnalysisHandlerExtension
import org.jetbrains.kotlin.kapt.base.KaptOptions
import org.jetbrains.kotlin.kapt.base.ProcessorLoader
import org.jetbrains.kotlin.kapt.base.util.doOpenInternalPackagesIfRequired
import org.jetbrains.kotlin.kapt.test.KaptTestDirectives.CLASSFILE_APT
import org.jetbrains.kotlin.kapt.test.KaptTestDirectives.INJECT_EXCEPTION_TYPE_ANNOTATION
import org.jetbrains.kotlin.kapt.test.KaptTestDirectives.INJECT_FIELD_TYPE_ANNOTATION
import org.jetbrains.kotlin.kapt.test.KaptTestDirectives.INJECT_PARAMETER_TYPE_ANNOTATION
import org.jetbrains.kotlin.kapt.test.KaptTestDirectives.MAP_DIAGNOSTIC_LOCATIONS
import org.jetbrains.kotlin.kapt.test.KaptTestDirectives.NON_EXISTENT_CLASS
import org.jetbrains.kotlin.kapt.test.dump.StubDumpProcessor
import org.jetbrains.kotlin.kapt.test.handlers.AbstractKaptHandler
import org.jetbrains.kotlin.kapt.test.integration.FirKaptExtensionForTests
import org.jetbrains.kotlin.kapt.util.CompilerConfigurationBackedKaptLogger
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.test.FirParser
import org.jetbrains.kotlin.test.builders.TestConfigurationBuilder
import org.jetbrains.kotlin.test.directives.ConfigurationDirectives.WITH_STDLIB
import org.jetbrains.kotlin.test.directives.FirDiagnosticsDirectives.FIR_PARSER
import org.jetbrains.kotlin.test.directives.assertEqualsToDump
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.model.DependencyKind
import org.jetbrains.kotlin.test.model.FrontendKinds
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.runners.AbstractKotlinCompilerTest
import org.jetbrains.kotlin.test.services.*
import org.jetbrains.kotlin.test.services.configuration.CommonEnvironmentConfigurator
import org.jetbrains.kotlin.test.services.configuration.JvmEnvironmentConfigurator

/**
 * Runs [StubDumpProcessor] over the classfile model ([CLASSFILE_APT], stubs and apt in one compilation, as in
 * [FirKaptAnalysisHandlerExtension]) and compares its dump with the stubs of the direct scheme.
 */
open class AbstractKaptClassfileDumpTest : AbstractKotlinCompilerTest() {
    init {
        doOpenInternalPackagesIfRequired()
    }

    override fun configure(builder: TestConfigurationBuilder): Unit = with(builder) {
        globalDefaults {
            frontend = FrontendKinds.FIR
            targetPlatform = JvmPlatforms.defaultJvmPlatform
            dependencyKind = DependencyKind.Binary
        }

        defaultDirectives {
            +MAP_DIAGNOSTIC_LOCATIONS
            FIR_PARSER with FirParser.LightTree
            +WITH_STDLIB
            +CLASSFILE_APT
        }

        useMetaTestConfigurators(::KaptMinJavaVersionSkipper, ::KaptClassfileAptSkipper)

        useConfigurators(
            ::CommonEnvironmentConfigurator,
            ::JvmEnvironmentConfigurator,
            ::KaptEnvironmentConfigurator,
            ::StubDumpEnvironmentConfigurator,
        )

        facadeStep(::JvmCompilerWithKaptFacade)
        handlersStep(KaptContextBinaryArtifact.Kind, CompilationStage.FIRST) {
            useHandlers(::StubDumpHandler)
        }
    }
}

/** Skips the cases that can't run over classfiles. */
class KaptClassfileAptSkipper(testServices: TestServices) : MetaTestConfigurator(testServices) {
    override val directiveContainers: List<DirectivesContainer>
        get() = listOf(KaptTestDirectives)

    override fun shouldSkipTest(): Boolean {
        val structure = testServices.moduleStructure
        val injections = listOf(INJECT_FIELD_TYPE_ANNOTATION, INJECT_PARAMETER_TYPE_ANNOTATION, INJECT_EXCEPTION_TYPE_ANNOTATION)
        val reason = when {
            structure.modules.any { it.javaFiles.isNotEmpty() } -> "the module has Java sources, Gradle falls back to KAPT3"
            injections.any { it in structure.allDirectives } -> "type annotations are injected into the stub converter's class nodes"
            else -> return false
        }
        testServices.assertions.assumeFalse(true) { "Not run over classfiles: $reason" }
        return true
    }
}

/** The KAPT extension of each module. */
class StubDumpExtensionProvider(@Suppress("unused") testServices: TestServices) : TestService {
    private val extensions = mutableMapOf<TestModule, StubDumpKaptExtension>()

    // Extensions are registered again for the stub step's configuration.
    fun getOrCreate(module: TestModule, options: KaptOptions): StubDumpKaptExtension = extensions.getOrPut(module) {
        StubDumpKaptExtension(StubDumpProcessor(NON_EXISTENT_CLASS in module.directives), options, MessageCollectorImpl())
    }

    operator fun get(module: TestModule): StubDumpKaptExtension = extensions.getValue(module)
}

private val TestServices.stubDumpExtensionProvider: StubDumpExtensionProvider by TestServices.testServiceAccessor()

class StubDumpEnvironmentConfigurator(testServices: TestServices) : EnvironmentConfigurator(testServices) {
    override val additionalServices: List<ServiceRegistrationData> = listOf(service(::StubDumpExtensionProvider))

    override fun configureCompilerConfiguration(configuration: CompilerConfiguration, module: TestModule) {
        // As in FirKaptIntegrationEnvironmentConfigurator: the extension doesn't apply to a configuration that skips bodies.
        configuration.skipBodies = false
    }

    override fun CompilerPluginRegistrar.ExtensionStorage.registerCompilerExtensions(
        module: TestModule,
        configuration: CompilerConfiguration,
    ) {
        val options = testServices.kaptOptionsProvider[module]
        FirAnalysisHandlerExtension.registerExtension(testServices.stubDumpExtensionProvider.getOrCreate(module, options))
    }
}

/**
 * KAPT with [processor] as its only processor. A failure is kept in [failure] for the handler, so that the dump is still compared when
 * KAPT only reports errors, e.g. javac's "cannot find symbol" after the last round.
 */
class StubDumpKaptExtension(
    val processor: StubDumpProcessor,
    options: KaptOptions,
    private val messageCollector: MessageCollectorImpl,
) : FirKaptAnalysisHandlerExtension(
    CompilerConfigurationBackedKaptLogger(options, CompilerConfiguration.create(messageCollector = messageCollector)),
) {
    var failure: String? = null
        private set

    override fun createProcessorLoader(): ProcessorLoader = FirKaptExtensionForTests.TestProcessorLoader(processor, logger)

    override fun doAnalysis(configuration: CompilerConfiguration): Boolean {
        val succeeded = super.doAnalysis(configuration)
        FirDiagnosticsCompilerResultsReporter.reportToMessageCollector(logger.configuration.diagnosticsCollector, logger.configuration)
        if (!succeeded) failure = messageCollector.toString()
        return true
    }
}

class StubDumpHandler(testServices: TestServices) : AbstractKaptHandler(testServices) {
    override fun processModule(module: TestModule, info: KaptContextBinaryArtifact) {
        val extension = testServices.stubDumpExtensionProvider[module]
        // How CompilerConfigurationBackedKaptLogger reports an exception: a crash, not an error reported by KAPT.
        extension.failure?.takeIf { "An exception occurred" in it }?.let { assertions.fail { "KAPT crashed:\n$it" } }
        val dump = runCatching { extension.processor.dump }.getOrElse { assertions.fail { "The processor did not run:\n${extension.failure}" } }
        assertEqualsToDump(extension = "txt", dump)
    }

    override fun processAfterAllModules(someAssertionWasFailed: Boolean) {}
}
