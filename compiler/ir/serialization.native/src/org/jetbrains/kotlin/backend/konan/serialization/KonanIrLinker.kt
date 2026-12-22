/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.serialization

import org.jetbrains.kotlin.backend.common.InlineFunctionResolver
import org.jetbrains.kotlin.backend.common.linkage.partial.PartialLinkageIssueSink
import org.jetbrains.kotlin.backend.common.linkage.partial.PartialLinkageSupportForLinker
import org.jetbrains.kotlin.backend.common.linkage.partial.createPartialLinkageSupportForLinker
import org.jetbrains.kotlin.backend.common.overrides.IrLinkerFakeOverrideProvider
import org.jetbrains.kotlin.backend.common.serialization.DeserializationStrategyResolver
import org.jetbrains.kotlin.backend.common.serialization.IrModuleDeserializerWithBuiltIns
import org.jetbrains.kotlin.backend.common.serialization.KotlinIrLinker
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.common.serialization.inlineFunctionProtoBodyIndex
import org.jetbrains.kotlin.backend.common.serialization.inlineFunctionParameterProtoBodyIndex
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrDiagnosticReporter
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.objcinterop.isObjCClass
import org.jetbrains.kotlin.ir.overrides.IrExternalOverridabilityCondition
import org.jetbrains.kotlin.ir.symbols.IrFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.util.KotlinMangler
import org.jetbrains.kotlin.ir.util.SymbolTable
import org.jetbrains.kotlin.ir.util.moduleFragment
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.isNativeStdlib
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary
import org.jetbrains.kotlin.library.metadata.isForwardDeclarationModule
import org.jetbrains.kotlin.utils.pollFirst

class KonanIrLinker(
    configuration: CompilerConfiguration,
    symbolTable: SymbolTable,
    friendModules: Map<KotlinLibrary, Collection<KotlinLibrary>>,
    private val cInteropModuleDeserializerFactory: CInteropModuleDeserializerFactory<*>,
    irDiagnosticReporter: IrDiagnosticReporter,
    private val librariesBeingCached: Map<KotlinLibrary, PartialCacheInfo>,
    externalOverridabilityConditions: List<IrExternalOverridabilityCondition>,
    partialLinkageIssueSink: PartialLinkageIssueSink? = null,
) : KotlinIrLinker(configuration, symbolTable, friendModules) {
    override fun isBuiltInModule(module: IrModuleFragment): Boolean {
        val klib = module.kotlinLibrary ?: return false
        return klib.isNativeStdlib
    }

    override val irMangler: KotlinMangler.IrMangler = KonanManglerIr

    override val partialLinkageSupport: PartialLinkageSupportForLinker = createPartialLinkageSupportForLinker(
        irFactory = symbolTable.irFactory,
        anyClass = anyClass,
        nothingClass = nothingClass,
        diagnosticReporter = irDiagnosticReporter,
        issueSink = partialLinkageIssueSink,
    )

    private val globalDeclarationTable = KonanGlobalDeclarationTable(null)

    override val fakeOverrideBuilder = IrLinkerFakeOverrideProvider(
        fileLocalSymbolProvider = fileLocalSymbolProvider,
        symbolTable = symbolTable,
        mangler = irMangler,
        partialLinkageSupport = partialLinkageSupport,
        platformSpecificClassFilter = K1LazyFakeOverrideClassFilter,
        fakeOverrideDeclarationTable = KonanDeclarationTable(globalDeclarationTable),
        externalOverridabilityConditions = externalOverridabilityConditions,
        isMultipleInheritedImplementationsAllowed = {
            // Properties of ObjC protocols are serialized as final, along with their getters and setters.
            // In case of intersection override, the usual logic of IrLinkerFakeOverrideBuilderStrategy.postProcessGeneratedFakeOverride()
            // will raise AMBIGUOUS_NON_OVERRIDDEN_CALLABLE_MEMBER, since properties in protocols are non-abstract.
            // So such properties are allowed to form intersection overrides without a partial linkage error. Native backend will handle them correctly.
            // However, this predicate is much wider to cover also other similar usecases.
            it.parentAsClass.isObjCClass()
        },
    )

    val inlineFunctionsFromCachedKlibs = mutableListOf<IrSimpleFunction>()

    override fun createModuleDeserializer(
        moduleFragment: IrModuleFragment,
        klib: KotlinLibrary?,
        strategyResolver: DeserializationStrategyResolver,
    ) = when {
        moduleFragment.descriptor.isForwardDeclarationModule -> {
            KonanForwardDeclarationModuleDeserializer(moduleFragment, this)
        }
        klib == null -> {
            error("Expecting kotlin library for module fragment ${moduleFragment.name}")
        }
        klib.isCInteropLibrary() -> {
            cInteropModuleDeserializerFactory.createIrModuleDeserializer(
                moduleFragment,
                klib,
                this,
            )
        }
        else -> {
            val deserializationStrategy = librariesBeingCached[klib]?.strategy ?: CacheDeserializationStrategy.WholeModule
            KonanPartialModuleDeserializer(
                this, moduleFragment, klib, strategyResolver, deserializationStrategy
            )
        }
    }

    fun findKonanModuleDeserializer(library: KotlinLibrary): KonanPartialModuleDeserializer? {
        return when (val deserializer = klibDeserializers[library]) {
            is KonanPartialModuleDeserializer -> deserializer
            is IrModuleDeserializerWithBuiltIns -> deserializer.delegate as? KonanPartialModuleDeserializer
            else -> null
        }
    }

    /**
     * Load bodies of all called inline functions, if not loaded already. This is needed when some dependency Klib were cached -
     * in general, their IR bodies are not loaded, because they are already compiled to native code which can be linked natively.
     * But the inline functions have to be inlined into the non-cached modules on the IR level, so their IR still needs to be loaded.
     * To solve this, we could load bodies of all inline functions unconditionally, but we avoid that by only scanning for the actually
     * used ones.
     *
     * Note that since Kotlin 2.5.0, inlining happens on the first stage of compilation, so new Klibs won't have any inline function
     * calls remaining. This step is therefore only needed for old Klibs, for which inlining still happens on the second stage.
     * That's also a reason for lazy loading - as more dependency Klibs will come from the 2.5.0+ compiler, less inline functions
     * will need to be inlined on the 2-nd stage.
     */
    fun loadInlineFunctionsFromCachedKlibs(
        irBuiltIns: IrBuiltIns,
        inlineFunctionResolver: InlineFunctionResolver,
        modulesWithInlineCalls: List<IrModuleFragment>,
    ) {
        val inlineFunctionsLoadQueue = mutableSetOf<IrSimpleFunction>()

        // Build fake overrides for already deserialized classes, so that any F/O symbols of inline functions are properly recognized
        // and can navigate to the real inline function.
        buildFakeOverrides(irBuiltIns)
        for (module in modulesWithInlineCalls) {
            module.acceptVoid(CalledLoadableInlineFunctionsCollector(inlineFunctionResolver, inlineFunctionsLoadQueue))
        }

        while (true) {
            val function = inlineFunctionsLoadQueue.pollFirst() ?: break
            val bodyIndex = function.inlineFunctionProtoBodyIndex ?: continue

            val signature = function.symbol.signature
                ?: error("No signature for ${function.render()}")
            val library = function.moduleFragment.kotlinLibrary!!
            val deserializer = findKonanModuleDeserializer(library)!!
            val fileDeserializationState = deserializer.getFileDeserializationState(signature.topLevelSignature())
            val declarationDeserializer = fileDeserializationState.declarationDeserializer

            with(declarationDeserializer) {
                function.withDeserializeBodies {
                    body = deserializeStatementBody(bodyIndex, function.startOffset) as IrBody
                    function.inlineFunctionProtoBodyIndex = null

                    for (parameter in parameters) {
                        parameter.inlineFunctionParameterProtoBodyIndex?.let { bodyIndex ->
                            parameter.defaultValue = deserializeExpressionBody(bodyIndex, parameter.startOffset)
                            parameter.inlineFunctionParameterProtoBodyIndex = null
                        }
                    }
                }
            }

            // Link and build F/Os, if needed, for everything that the inline function body references.
            drainDeserializationQueue()
            buildFakeOverrides(irBuiltIns)

            // Scan the loaded body for any additional calls of inline functions.
            function.acceptVoid(CalledLoadableInlineFunctionsCollector(inlineFunctionResolver, inlineFunctionsLoadQueue))

            inlineFunctionsFromCachedKlibs += function
        }
    }

    private class CalledLoadableInlineFunctionsCollector(
        private val inlineFunctionResolver: InlineFunctionResolver,
        private val calledLoadableFunctions: MutableSet<IrSimpleFunction>,
    ) : IrVisitorVoid() {
        override fun visitElement(element: IrElement) {
            element.acceptChildrenVoid(this)
        }

        override fun visitCall(expression: IrCall) {
            visitInlineableCall(expression.symbol)
            super.visitCall(expression)
        }

        override fun visitFunctionReference(expression: IrFunctionReference) {
            visitInlineableCall(expression.symbol)
            super.visitFunctionReference(expression)
        }

        override fun visitPropertyReference(expression: IrPropertyReference) {
            visitInlineableCall(expression.getter)
            visitInlineableCall(expression.setter)
            super.visitPropertyReference(expression)
        }

        private fun visitInlineableCall(symbol: IrFunctionSymbol?) {
            if (symbol is IrSimpleFunctionSymbol) {
                visitInlineableCall(symbol)
            }
        }

        private fun visitInlineableCall(symbol: IrSimpleFunctionSymbol) {
            val inlineFunction = inlineFunctionResolver.getFunctionDeclaration(symbol) as? IrSimpleFunction ?: return
            if (inlineFunction.body == null && inlineFunction.inlineFunctionProtoBodyIndex != null) {
                calledLoadableFunctions.add(inlineFunction)
            }
        }
    }
}
