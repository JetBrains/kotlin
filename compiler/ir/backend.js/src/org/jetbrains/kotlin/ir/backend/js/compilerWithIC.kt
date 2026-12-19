/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.backend.js

import org.jetbrains.kotlin.backend.common.KlibDAG
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfigurationKey
import org.jetbrains.kotlin.config.phaser.PhaserState
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.backend.js.ic.IrCompilerICInterface
import org.jetbrains.kotlin.ir.backend.js.ic.JsModuleArtifact
import org.jetbrains.kotlin.ir.backend.js.ic.JsSrcFileArtifact
import org.jetbrains.kotlin.ir.backend.js.ic.PlatformDependentICContext
import org.jetbrains.kotlin.ir.backend.js.lower.collectNativeImplementations
import org.jetbrains.kotlin.ir.backend.js.lower.generateJsTests
import org.jetbrains.kotlin.ir.backend.js.lower.moveBodilessDeclarationsToSeparatePlace
import org.jetbrains.kotlin.ir.backend.js.transformers.irToJs.IrModuleToJsTransformer
import org.jetbrains.kotlin.ir.backend.js.transformers.irToJs.JsIrProgramFragments
import org.jetbrains.kotlin.ir.declarations.IrFactory
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImplForJsIC
import org.jetbrains.kotlin.ir.util.SymbolTable
import org.jetbrains.kotlin.js.config.JSConfigurationKeys
import org.jetbrains.kotlin.js.config.JsGenerationGranularity
import java.io.File

class JsICContext(private val granularity: JsGenerationGranularity) :
    PlatformDependentICContext<JsModuleArtifact, JsSrcFileArtifact, JsIrProgramFragments, JsIrBackendContext> {
    override fun getICCacheStableKeys(): Set<CompilerConfigurationKey<*>> =
        setOf(
            JSConfigurationKeys.LIBRARIES,
            JSConfigurationKeys.FRIEND_LIBRARIES,
            JSConfigurationKeys.INCLUDES
        )

    override fun createIrFactory(): IrFactory =
        IrFactoryImplForJsIC(WholeWorldStageController())

    override fun createBackendContext(
        mainModule: IrModuleFragment,
        irBuiltIns: IrBuiltIns,
        symbolTable: SymbolTable,
        configuration: CompilerConfiguration,
        klibDag: KlibDAG,
    ): JsIrBackendContext {
        return JsIrBackendContext(
            mainModule,
            irBuiltIns,
            symbolTable,
            configuration = configuration,
            klibDag = klibDag,
            incrementalCacheEnabled = true,
        )
    }

    override fun createCompiler(
        mainModule: IrModuleFragment,
        irBuiltIns: IrBuiltIns,
        configuration: CompilerConfiguration,
        context: JsIrBackendContext,
    ): IrCompilerICInterface<JsIrProgramFragments> =
        JsIrCompilerWithIC(mainModule, context, granularity)

    override fun createSrcFileArtifact(srcFilePath: String, fragments: JsIrProgramFragments?, astArtifact: File?): JsSrcFileArtifact =
        JsSrcFileArtifact(srcFilePath, fragments, astArtifact)

    override fun createModuleArtifact(
        moduleName: String,
        fileArtifacts: List<JsSrcFileArtifact>,
        artifactsDir: File?,
        forceRebuild: Boolean,
        externalModuleName: String?,
    ): JsModuleArtifact =
        JsModuleArtifact(moduleName, fileArtifacts, artifactsDir, forceRebuild, externalModuleName)
}

class JsIrCompilerWithIC(
    private val mainModule: IrModuleFragment,
    private val context: JsIrBackendContext,
    private val granularity: JsGenerationGranularity,
) : IrCompilerICInterface<JsIrProgramFragments> {

    override fun compile(allModules: Collection<IrModuleFragment>, dirtyFiles: Collection<IrFile>): List<() -> JsIrProgramFragments> {
        val shouldGeneratePolyfills = context.configuration.getBoolean(JSConfigurationKeys.GENERATE_POLYFILLS)

        allModules.forEach {
            if (shouldGeneratePolyfills) {
                collectNativeImplementations(context, it)
            }
            moveBodilessDeclarationsToSeparatePlace(context, it)
        }

        generateJsTests(context, mainModule)

        lowerPreservingTags(allModules, context, context.irFactory.stageController as WholeWorldStageController)

        val transformer = IrModuleToJsTransformer(context)
        return transformer.makeIrFragmentsGenerators(dirtyFiles, allModules, granularity)
    }
}

fun lowerPreservingTags(
    modules: Iterable<IrModuleFragment>,
    context: JsIrBackendContext,
    controller: WholeWorldStageController
) {
    // Lower all the things
    controller.currentStage = 0

    val phaserState = PhaserState()
    jsLowerings.forEachIndexed { i, lowering ->
        controller.currentStage = i + 1
        modules.forEach { module ->
            lowering.invoke(context.phaseConfig, phaserState, context, module)
        }
    }

    controller.currentStage = jsLowerings.size + 1
}
