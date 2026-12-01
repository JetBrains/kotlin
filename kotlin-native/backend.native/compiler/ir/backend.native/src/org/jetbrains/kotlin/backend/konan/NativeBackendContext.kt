/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import llvm.LLVMTypeRef
import org.jetbrains.kotlin.backend.common.InlineClassesUtils
import org.jetbrains.kotlin.backend.common.ir.KlibSharedVariablesManager
import org.jetbrains.kotlin.backend.common.linkage.partial.createPartialLinkageSupportForLowerings
import org.jetbrains.kotlin.backend.konan.cexport.CAdapterExportedElements
import org.jetbrains.kotlin.backend.konan.driver.BasicNativeBackendPhaseContext
import org.jetbrains.kotlin.backend.konan.ir.BackendNativeSymbols
import org.jetbrains.kotlin.backend.konan.ir.ClassLayoutBuilder
import org.jetbrains.kotlin.backend.konan.ir.GlobalHierarchyAnalysisResult
import org.jetbrains.kotlin.backend.konan.llvm.KonanMetadata
import org.jetbrains.kotlin.backend.konan.lower.BridgesSupport
import org.jetbrains.kotlin.backend.konan.lower.EnumsSupport
import org.jetbrains.kotlin.backend.konan.lower.NativeInnerClassesSupport
import org.jetbrains.kotlin.backend.konan.objcexport.ObjCExportCodeSpec
import org.jetbrains.kotlin.backend.konan.objcexport.ObjCExportedInterface
import org.jetbrains.kotlin.backend.konan.serialization.*
import org.jetbrains.kotlin.builtins.KotlinBuiltIns
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.config.LoggingContext
import org.jetbrains.kotlin.descriptors.ValueClassBackendAgnosticApi
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.KtDiagnosticReporterWithImplicitIrBasedContext
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.ir.irAttribute
import org.jetbrains.kotlin.ir.types.IrTypeSystemContext
import org.jetbrains.kotlin.ir.types.IrTypeSystemContextImpl
import org.jetbrains.kotlin.ir.util.ReferenceSymbolTable
import org.jetbrains.kotlin.ir.util.isTrivialGetter
import org.jetbrains.kotlin.ir.util.moduleFragment
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.utils.addToStdlib.getOrSetIfNull
import java.util.concurrent.ConcurrentHashMap

private var IrClass.layoutBuilder: ClassLayoutBuilder? by irAttribute(copyByDefault = false)

/**
 * @property irModules The list of IR module fragments in the reverse topological order. This list only contains IR modules
 *   that are treated as "useful", i.e. each of them either was explicitly passed via CLI argument to the compiler or was loaded
 *   from the Kotlin/Native distribution implicitly and has at least one declaration that has been loaded/linked from it.
 *   The order is important, e.g., for calling the eager initializers of the libraries, see [LinkKlibsOutput.irModules].
 */
internal class NativeBackendContext(
        config: NativeSecondStageCompilationConfig,
        val builtIns: KotlinBuiltIns,
        override val irBuiltIns: IrBuiltIns,
        val irModules: List<IrModuleFragment>,
        val irLinker: KonanIrLinker,
        override val symbols: BackendNativeSymbols,
        override val symbolTable: ReferenceSymbolTable,
        val irDependencies: CollectedIrDependencies,
) : BasicNativeBackendPhaseContext(config), NativeLoweringContext {
    override val configuration get() = config.configuration

    override val irFactory: IrFactory = IrFactoryImpl

    override val optimizeLoopsOverUnsignedArrays = true

    @OptIn(ValueClassBackendAgnosticApi::class)
    override val inlineClassesUtils: InlineClassesUtils = object : InlineClassesUtils {
        override fun isClassInlineLike(klass: IrClass): Boolean =
                klass.isInlineClass(treatCompatibleFullValueClassesAsInline = true)
    }
    override val innerClassesSupport: NativeInnerClassesSupport by lazy { NativeInnerClassesSupport(irFactory) }
    override val bridgesSupport by lazy { BridgesSupport(irBuiltIns, symbols, irFactory) }
    override val enumsSupport by lazy { EnumsSupport(irBuiltIns, irFactory) }

    override val sharedVariablesManager by lazy {
        // Creating lazily because builtIns module seems to be incomplete during `link` test;
        // TODO: investigate this.
        KlibSharedVariablesManager(symbols)
    }

    override fun log(message: String) {
        super<BasicNativeBackendPhaseContext>.log(message)
    }

    val moduleDeserializerProvider by lazy {
        ModuleDeserializerProvider(config.librariesToCache, config.cachedLibraries, irLinker)
    }

    private val inlineFunctionDeserializers = ConcurrentHashMap<KonanPartialModuleDeserializer, InlineFunctionDeserializer>()

    fun getInlineFunctionDeserializer(function: IrFunction): InlineFunctionDeserializer {
        val deserializer = moduleDeserializerProvider.getDeserializerOrNull(function)
                ?: error("No module deserializer for ${function.render()}")
        return inlineFunctionDeserializers.getOrPut(deserializer) {
            InlineFunctionDeserializer(irBuiltIns, deserializer, config.cachedLibraries, irLinker)
        }
    }

    private val rawValGetterDeserializers = mutableMapOf<KonanPartialModuleDeserializer, RawValGetterDeserializer>()

    /**
     * Returns `true` if this is a `val` getter that was defined to be a raw read of the backing field.
     *
     * * for getters declared in a cached dependency, returns `isRawValGetter` that was computed before
     *   all the lowerings took place in that cache (see [RawValGettersSerializer])
     * * for getters declared in the current module, delegates to [IrSimpleFunction.isTrivialGetter]
     *
     *  When this returns `true` it does not mean, that the getter will only issue a read; it only means that it was originally defined that
     *  way. In the final version it may, for example, include a call to static initializers.
     *
     *  **NOTE**: only use as an optimization hint: when used in the current module, care must be taken: the result of
     *           [IrSimpleFunction.isTrivialGetter] may change after some lowerings, making this return `false` (e.g. after static initializers),
     *           while the similar getters from cache will continue returning `true`.
     */
    // TODO(KT-92423): consider saving this to an `irFlag` before all the lowerings.
    fun isRawValGetter(function: IrSimpleFunction): Boolean {
        if (function.correspondingPropertySymbol?.owner?.isVar != false)
            return false
        val deserializer = moduleDeserializerProvider.getDeserializerOrNull(function)
                ?: return function.isTrivialGetter // Function from current module.

        val signature = function.symbol.signature ?: return false
        val rawValGetterDeserializer = rawValGetterDeserializers.getOrPut(deserializer) {
            RawValGetterDeserializer(config.cachedLibraries, deserializer)
        }
        return signature in rawValGetterDeserializer.rawValGetterSignatures
    }

    private val classInfoDeserializers = ConcurrentHashMap<KonanPartialModuleDeserializer, ClassInfoDeserializer>()

    /** Returns `null` if [irClass] is not from a cache. */
    fun getClassInfoDeserializer(irClass: IrClass): ClassInfoDeserializer? {
        val deserializer = moduleDeserializerProvider.getDeserializerOrNull(irClass) ?: return null
        return classInfoDeserializers.getOrPut(deserializer) {
            ClassInfoDeserializer(config.cachedLibraries, irBuiltIns, deserializer)
        }
    }

    fun getLayoutBuilder(irClass: IrClass): ClassLayoutBuilder {
        (irClass.metadata as? KonanMetadata.Class)?.layoutBuilder?.let {
            return it
        }
        synchronized(irClass) {
            return irClass::layoutBuilder.getOrSetIfNull { ClassLayoutBuilder(irClass, this) }
        }
    }

    lateinit var globalHierarchyAnalysisResult: GlobalHierarchyAnalysisResult

    override val typeSystem: IrTypeSystemContext
        get() = IrTypeSystemContextImpl(irBuiltIns)

    var cAdapterExportedElements: CAdapterExportedElements? = null
    var objCExportedInterface: ObjCExportedInterface? = null
    var objCExportCodeSpec: ObjCExportCodeSpec? = null

    fun ghaEnabled() = ::globalHierarchyAnalysisResult.isInitialized

    val stdlibModule
        get() = this.irBuiltIns.anyClass.owner.moduleFragment

    val declaredLocalArrays: MutableMap<String, LLVMTypeRef> = HashMap()

    val targetAbiInfo = config.target.abiInfo

    override fun dispose() {}

    override val partialLinkageSupport = createPartialLinkageSupportForLowerings(
            KtDiagnosticReporterWithImplicitIrBasedContext(
                    configuration.diagnosticsCollector,
                    config.languageVersionSettings,
                    configuration.parseTreeKind,
            ),
            config.partialLinkageIssues,
    )
}

internal class ContextLogger(val context: LoggingContext) {
    operator fun String.unaryPlus() = context.log { this }
}

internal fun LoggingContext.logMultiple(messageBuilder: ContextLogger.() -> Unit) {
    if (!inVerbosePhase) return
    with(ContextLogger(this)) { messageBuilder() }
}
