/*
 * KODEE (KoDeE) hot-dump support — Architecture II (see kodee-native/docs/BACKLOG.md).
 *
 * Invokes IrGenerationExtensions AFTER cross-module inlining, when the dump pipeline
 * opts in via KODEE_DUMP_AFTER_INLINE=1 (kodee-native tools/hotdump + hotproject set it).
 * The default application point — Fir2Ir's applyIrGenerationExtensions — runs
 * PRE-inlining, so inline library functions appear in the dump as ordinary calls and
 * elided default arguments serialize as (nop) stubs; past the inliner their bodies are
 * spliced (reified type arguments included) and defaults are materialized at call
 * sites. The kodee dump plugin NO-OPS its frontend invocation when the env is set, so
 * each extension runs exactly once, here. Env-gated: default compiler behavior is
 * untouched, and a missing env means this code path costs one getenv.
 */

package org.jetbrains.kotlin.backend.konan.driver.phases

import org.jetbrains.kotlin.backend.common.extensions.DeclarationFinder
import org.jetbrains.kotlin.backend.common.extensions.IrGeneratedDeclarationsRegistrar
import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.backend.konan.NativeBackendContext
import org.jetbrains.kotlin.cli.common.messages.CompilerMessageSourceLocation
import org.jetbrains.kotlin.compiler.plugin.getCompilerExtensions
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.LanguageVersionSettings
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.diagnostics.DiagnosticContext
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtSourcelessDiagnosticFactory
import org.jetbrains.kotlin.AbstractKtSourceElement
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.IrDiagnosticReporter
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.ObsoleteDescriptorBasedAPI
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.IrConstructorSymbol
import org.jetbrains.kotlin.ir.symbols.IrPropertySymbol
import org.jetbrains.kotlin.ir.symbols.IrSimpleFunctionSymbol
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.util.ReferenceSymbolTable
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.platform.TargetPlatform

internal fun runPostInlineIrGenerationExtensions(
        configuration: CompilerConfiguration,
        context: NativeBackendContext,
        modules: List<IrModuleFragment>,
) {
    val extensions = configuration.getCompilerExtensions(IrGenerationExtension)
    if (extensions.isEmpty()) return
    if (System.getenv("KODEE_DEBUG_DUMP") != null) {
        System.err.println(
            "[kodee] post-inline hook: ${extensions.size} extension(s), modules=" +
                    modules.joinToString(",") { "<${it.name.asString()}>files=${it.files.size}" }
        )
    }
    val pluginContext = PostInlinePluginContext(context)
    for (extension in extensions) {
        for (module in modules) {
            extension.generate(module, pluginContext)
        }
    }
}

/**
 * A minimal IrPluginContext for the post-inline extension invocation. The only real
 * consumer (the kodee dump plugin) uses irBuiltIns/irFactory (via IrGeneratorContext)
 * and the deprecated reference-lookup API to PROBE for a classpath marker — which is
 * absent in native/klib pipelines, so every lookup returning empty reproduces the
 * frontend behavior (the probe misses, the JVM trampoline pass no-ops).
 */
private class PostInlinePluginContext(private val backend: NativeBackendContext) : IrPluginContext {
    override val irBuiltIns: IrBuiltIns get() = backend.irBuiltIns
    override val languageVersionSettings: LanguageVersionSettings get() = backend.configuration.languageVersionSettings
    override val afterK2: Boolean get() = true
    override val platform: TargetPlatform? get() = null
    override val diagnosticReporter: IrDiagnosticReporter get() = PostInlineDiagnosticReporter
    override val metadataDeclarationRegistrar: IrGeneratedDeclarationsRegistrar get() = PostInlineRegistrar

    override fun finderForBuiltins(): DeclarationFinder = PostInlineFinder
    override fun finderForSource(fromFile: IrFile): DeclarationFinder = PostInlineFinder

    @Deprecated("Please use `finderForBuiltins()` or `finderForSource(fromFile)` instead.", level = DeprecationLevel.WARNING)
    override fun referenceClass(classId: ClassId): IrClassSymbol? = null

    @Deprecated("Please use `finderForBuiltins()` or `finderForSource(fromFile)` instead.", level = DeprecationLevel.WARNING)
    override fun referenceClassifier(classId: ClassId): IrSymbol? = null

    @Deprecated("Please use `finderForBuiltins()` or `finderForSource(fromFile)` instead.", level = DeprecationLevel.WARNING)
    override fun referenceConstructors(classId: ClassId): Collection<IrConstructorSymbol> = emptyList()

    @Deprecated("Please use `finderForBuiltins()` or `finderForSource(fromFile)` instead.", level = DeprecationLevel.WARNING)
    override fun referenceFunctions(callableId: CallableId): Collection<IrSimpleFunctionSymbol> = emptyList()

    @Deprecated("Please use `finderForBuiltins()` or `finderForSource(fromFile)` instead.", level = DeprecationLevel.WARNING)
    override fun referenceProperties(callableId: CallableId): Collection<IrPropertySymbol> = emptyList()

    override fun recordLookup(declaration: IrDeclarationWithName, fromFile: IrFile) {}

    @OptIn(ObsoleteDescriptorBasedAPI::class)
    @ObsoleteDescriptorBasedAPI
    override val symbolTable: ReferenceSymbolTable
        get() = backend.symbolTable
}

private object PostInlineFinder : DeclarationFinder {
    override fun findClass(classId: ClassId): IrClassSymbol? = null
    override fun findClassifier(classId: ClassId): IrSymbol? = null
    override fun findConstructors(classId: ClassId): Collection<IrConstructorSymbol> = emptyList()
    override fun findFunctions(callableId: CallableId): Collection<IrSimpleFunctionSymbol> = emptyList()
    override fun findProperties(callableId: CallableId): Collection<IrPropertySymbol> = emptyList()
}

/** Discards every generated-declaration registration: the post-inline hook generates none. */
private object PostInlineRegistrar : IrGeneratedDeclarationsRegistrar() {
    override fun getMetadataVisibleAnnotationsForElement(declaration: IrDeclaration): MutableList<IrAnnotation> = mutableListOf()
    override fun addMetadataVisibleAnnotationsToElement(declaration: IrDeclaration, annotations: List<IrAnnotation>) {}
    override fun registerFunctionAsMetadataVisible(irFunction: IrSimpleFunction) {}
    override fun registerConstructorAsMetadataVisible(irConstructor: IrConstructor) {}
    override fun registerPropertyAsMetadataVisible(irProperty: IrProperty) {}
    override fun registerClassAsMetadataVisible(irClass: IrClass) {}
    override fun addCustomMetadataExtension(irDeclaration: IrDeclaration, pluginId: String, data: ByteArray) {}
    override fun getCustomMetadataExtension(irDeclaration: IrDeclaration, pluginId: String): ByteArray? = null
}

/** Discards all diagnostics reported by an extension at the post-inline point. */
private object PostInlineDiagnosticReporter : IrDiagnosticReporter {
    override fun at(irElement: IrElement, containingIrFile: IrFile, sourceElement: AbstractKtSourceElement?): IrDiagnosticReporter.IrDiagnosticContext =
            PostInlineDiagnosticContext

    override fun atPotentiallyNonSource(irElement: IrElement, containingIrFile: IrFile?): IrDiagnosticReporter.IrDiagnosticContext =
            PostInlineDiagnosticContext

    override fun report(factory: KtSourcelessDiagnosticFactory, message: String, location: CompilerMessageSourceLocation?) {}
    override val hasErrors: Boolean get() = false

    private object PostInlineDiagnosticContext : IrDiagnosticReporter.IrDiagnosticContext,
            org.jetbrains.kotlin.diagnostics.DiagnosticContext by org.jetbrains.kotlin.diagnostics.DiagnosticContext.Default {
        override val sourceElement: AbstractKtSourceElement? get() = null
        override fun equals(other: Any?): Boolean = other === this
        override fun hashCode(): Int = 0
        override fun report(factory: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory0) {}
        override fun <A : Any> report(factory: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory1<A>, a: A) {}
        override fun <A : Any, B : Any> report(factory: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory2<A, B>, a: A, b: B) {}
        override fun <A : Any, B : Any, C : Any> report(factory: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory3<A, B, C>, a: A, b: B, c: C) {}
        override fun <A : Any, B : Any, C : Any, D : Any> report(factory: org.jetbrains.kotlin.diagnostics.KtDiagnosticFactory4<A, B, C, D>, a: A, b: B, c: C, d: D) {}
    }
}
