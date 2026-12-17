/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.DeprecatedCompilerApi
import org.jetbrains.kotlin.backend.common.serialization.SignatureAndKind
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.common.serialization.signatureAndKindOrNull
import org.jetbrains.kotlin.backend.konan.serialization.IrDependencies
import org.jetbrains.kotlin.backend.konan.serialization.KonanIrLinker
import org.jetbrains.kotlin.ir.IrBasedFunctionFactory.Companion.isFunctionInterfaceFile
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.path
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.*
import org.jetbrains.kotlin.ir.util.IrTreeSymbolsVisitor
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary
import org.jetbrains.kotlin.library.uniqueName

/** The [IrDependencies] of each of the files being cached by the current compilation. */
internal class CollectedIrDependencies(private val dependencies: Map<KotlinLibrary, Map<String, IrDependencies>>) {
    /** The dependencies of the file of [library] with the given [filePath]. */
    fun of(library: KotlinLibrary, filePath: String): IrDependencies =
            dependencies[library]?.get(filePath)
                    ?: error("No IR dependencies have been collected for $filePath of ${library.uniqueName}")
}

/**
 * Collects the [IrDependencies] of the files of [librariesBeingCached].
 *
 * Must be called when all the reachable declarations have been deserialized, but before [KonanIrLinker.finalizeIrLinkage]:
 * the latter runs the partial linkage, which replaces every reference it finds unusable with a linkage error, so the reference
 * is gone from the IR, though the code generated for the file depends on what has been referenced.
 */
internal fun collectIrDependencies(linker: KonanIrLinker, librariesBeingCached: Collection<KotlinLibrary>) =
        CollectedIrDependencies(librariesBeingCached.associateWith { library ->
            val moduleDeserializer = linker.findKonanModuleDeserializer(library) ?: return@associateWith emptyMap()
            val collector = IrDependenciesCollector(linker)
            moduleDeserializer.moduleFragment.files
                    .filterNot { it.isFunctionInterfaceFile } // Skip generated on the fly files.
                    .associate { it.path to collector.collect(it) }
        })

private class IrDependenciesCollector(linker: KonanIrLinker) {
    // In the order the IR linker looks a declaration up. The others (C-interop libraries, forward declarations) aren't tracked.
    private val moduleDeserializers = linker.allModuleDeserializers.mapNotNull { moduleDeserializer ->
        moduleDeserializer.moduleFragment.kotlinLibrary?.let { linker.findKonanModuleDeserializer(it) }
    }
    private val fileReferences = hashMapOf<IrFile, IrDependencies.FileReference?>()
    private val declaringFiles = hashMapOf<SignatureAndKind, IrDependencies.FileReference?>()

    fun collect(irFile: IrFile): IrDependencies {
        val visitor = Visitor(irFile)
        irFile.acceptVoid(visitor)

        return IrDependencies(visitor.referencedFiles)
    }

    // A C-interop library isn't split into files and isn't tracked here: a change in it renders its dependents' caches stale as a whole.
    private fun IrFile.toReference(): IrDependencies.FileReference? = fileReferences.getOrPut(this) {
        module.kotlinLibrary.takeUnless { isFunctionInterfaceFile || it?.isCInteropLibrary() == true }?.let { library ->
            IrDependencies.FileReference(
                    libraryName = library.uniqueName,
                    fileId = CacheSupport.cacheFileId(packageFqName.asString(), path)
            )
        }
    }

    /**
     * Finds the file declaring the top-level declaration with the given signature the same way the IR linker does:
     * it is the one of the first library to declare it,
     * see [org.jetbrains.kotlin.backend.common.serialization.KotlinIrLinker.findAndEnqueueSymbolOrUnbound].
     * See [org.jetbrains.kotlin.backend.common.KlibDAG.duplicatedSignatures] for what happens to the caches
     * when another library starts declaring it.
     *
     * There is no such file if the declaration is missing, see [org.jetbrains.kotlin.backend.common.KlibDAG.unresolvedSignatures].
     * For what happens to the caches when it appears, or if whoever declares it is not tracked, see [toReference].
     */
    private fun findDeclaringFile(topLevelSignatureAndKind: SignatureAndKind): IrDependencies.FileReference? {
        if (topLevelSignatureAndKind in declaringFiles)
            return declaringFiles[topLevelSignatureAndKind]

        val irFile = moduleDeserializers.firstNotNullOfOrNull { it.findFileDeclaring(topLevelSignatureAndKind) }

        return irFile?.toReference().also { declaringFiles[topLevelSignatureAndKind] = it }
    }

    private inner class Visitor(irFile: IrFile) : IrTreeSymbolsVisitor() {
        private val handledSymbols = mutableSetOf<IrSymbol>()
        private val referenceOnSelf = irFile.toReference()

        val referencedFiles = linkedSetOf<IrDependencies.FileReference>()

        override fun visitDeclaredSymbol(container: IrElement, symbol: IrSymbol) {
            // The declarations of the file itself are of no interest.
        }

        /**
         * A deserialized annotation computes both its class and its type out of its constructor's owner, and that
         * fails if the constructor is still unbound (moreover, the type can't be computed later then). So neither is
         * touched here; the constructor alone is enough, as the class is declared in the same file.
         */
        @OptIn(DeprecatedCompilerApi::class)
        override fun visitAnnotation(expression: IrAnnotation) {
            visitReferencedConstructor(expression, expression.symbol)
            expression.typeArguments.forEach { type -> type?.let { visitTypeRecursively(expression, it) } }
            visitElement(expression)
        }

        override fun visitSymbol(container: IrElement, symbol: IrSymbol) {
            when (symbol) {
                is IrClassSymbol, is IrFunctionSymbol, is IrPropertySymbol, is IrFieldSymbol, is IrEnumEntrySymbol -> {
                    if (handledSymbols.add(symbol))
                        handleReferencedSymbol(symbol)
                }
                // All the others are either local (variables, parameters, etc.) or don't affect the code (type aliases).
                else -> Unit
            }
        }

        private fun handleReferencedSymbol(symbol: IrSymbol) {
            val reference = if (symbol.isBound)
                ((symbol.owner as IrDeclaration).getPackageFragment() as? IrFile)?.toReference()
            else {
                // An unbound symbol is either a fake override, which is yet to be built, or a missing declaration. Whichever
                // it is, the file to depend on is the one declaring its top-level declaration, if there is any.

                // A private declaration can't come from another file.
                val signatureAndKind = symbol.signatureAndKindOrNull?.takeIf { it.signature.isPubliclyVisible } ?: return
                val topLevel = signatureAndKind.topLevelOrNull() ?: return
                findDeclaringFile(topLevel)
            }

            if (reference != null && reference != referenceOnSelf) // Skip loops.
                referencedFiles.add(reference)
        }
    }
}
