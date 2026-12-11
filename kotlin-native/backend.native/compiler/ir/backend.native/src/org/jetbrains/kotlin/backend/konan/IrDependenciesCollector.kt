/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan

import org.jetbrains.kotlin.DeprecatedCompilerApi
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.konan.serialization.CacheDeserializationStrategy
import org.jetbrains.kotlin.backend.konan.serialization.IrDependencies
import org.jetbrains.kotlin.backend.konan.serialization.KonanIrLinker
import org.jetbrains.kotlin.backend.konan.serialization.KonanPartialModuleDeserializer
import org.jetbrains.kotlin.ir.IrBasedFunctionFactory.Companion.isFunctionInterfaceFile
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.path
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.*
import org.jetbrains.kotlin.ir.util.IdSignature
import org.jetbrains.kotlin.ir.util.IrTreeSymbolsVisitor
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary
import org.jetbrains.kotlin.library.uniqueName

/** The [IrDependencies] of each of the files being cached by the current compilation. */
internal class CollectedIrDependencies(private val dependencies: Map<KotlinLibrary, Map<String, IrDependencies>>) {
    /** The dependencies of all the files of [library] selected by [strategy] taken together. */
    fun of(library: KotlinLibrary, strategy: CacheDeserializationStrategy): IrDependencies =
            IrDependencies.merge(dependencies[library].orEmpty().filterKeys { strategy.contains(it) }.values.toList())

    companion object {
        val EMPTY = CollectedIrDependencies(emptyMap())
    }
}

/**
 * Collects the [IrDependencies] of the files of [librariesBeingCached].
 *
 * Must be called when all the reachable declarations have been deserialized, but before [KonanIrLinker.finalizeIrLinkage]:
 * the latter runs the partial linkage, which replaces every reference it finds unusable with a linkage error, so the reference
 * is gone from the IR, though the code generated for the file depends on what has been referenced.
 */
internal fun collectIrDependencies(linker: KonanIrLinker, librariesBeingCached: Collection<KotlinLibrary>) = when {
    librariesBeingCached.isEmpty() -> {
        CollectedIrDependencies.EMPTY
    }
    else -> CollectedIrDependencies(librariesBeingCached.associateWith { library ->
        val moduleDeserializer = linker.findKonanModuleDeserializer(library) ?: return@associateWith emptyMap()
        val collector = IrDependenciesCollector(linker, moduleDeserializer)
        moduleDeserializer.moduleFragment.files
                .filterNot { it.isFunctionInterfaceFile } // Skip generated on the fly files.
                .associate { it.path to collector.collect(it) }
    })
}

private class IrDependenciesCollector(
        private val linker: KonanIrLinker,
        private val moduleDeserializer: KonanPartialModuleDeserializer,
) {
    private sealed class Declarer {
        object Nobody : Declarer()
        object Untracked : Declarer()
        class File(val reference: IrDependencies.FileReference) : Declarer()
    }

    private val allModuleDeserializers = linker.allModuleDeserializers
    private val fileReferences = hashMapOf<IrFile, IrDependencies.FileReference?>()
    private val declarers = hashMapOf<IdSignature, Declarer>()

    fun collect(irFile: IrFile): IrDependencies {
        val visitor = Visitor(irFile)
        irFile.acceptVoid(visitor)

        return IrDependencies(visitor.referencedFiles, visitor.unresolvedSignatures)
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
     * Finds who declares the top-level declaration with the given signature the same way the IR linker does,
     * see [org.jetbrains.kotlin.backend.common.serialization.KotlinIrLinker.deserializeOrReturnUnboundIrSymbolIfPartialLinkageEnabled].
     */
    private fun findDeclarer(topLevelSignature: IdSignature): Declarer = declarers.getOrPut(topLevelSignature) {
        val declaringModuleDeserializer = moduleDeserializer
                .takeIf { it.preferLinkingToTheCurrentModule && topLevelSignature in it }
                ?: allModuleDeserializers.firstOrNull { topLevelSignature in it }
                ?: return@getOrPut Declarer.Nobody
        // The forward declarations don't belong to any library.
        val library = declaringModuleDeserializer.moduleFragment.kotlinLibrary ?: return@getOrPut Declarer.Untracked
        val irFile = linker.findKonanModuleDeserializer(library)?.findFileDeclaring(topLevelSignature)
        irFile?.toReference()?.let { Declarer.File(it) } ?: Declarer.Untracked
    }

    private inner class Visitor(irFile: IrFile) : IrTreeSymbolsVisitor() {
        private val handledSymbols = mutableSetOf<IrSymbol>()
        private val referenceOnSelf = irFile.toReference()

        val referencedFiles = linkedSetOf<IrDependencies.FileReference>()
        val unresolvedSignatures = linkedSetOf<IdSignature.CommonSignature>()

        override fun visitDeclaredSymbol(container: IrElement, symbol: IrSymbol) {
            // The declarations of the file itself are of no interest.
        }

        /**
         * A deserialized annotation computes both its class and its type out of its constructor's owner, and that
         * fails if the constructor is still unbound (moreover, the type can't be computed later then). So neither is
         * touched here; the constructor alone is enough, as the class is declared in the same file.
         */
        override fun visitAnnotationUsage(annotationUsage: IrAnnotation) = visitAnnotationByConstructor(annotationUsage)
        override fun visitAnnotation(expression: IrAnnotation) = visitAnnotationByConstructor(expression)

        @OptIn(DeprecatedCompilerApi::class)
        private fun visitAnnotationByConstructor(annotation: IrAnnotation) {
            visitReferencedConstructor(annotation, annotation.symbol)
            annotation.typeArguments.forEach { type -> type?.let { visitTypeRecursively(annotation, it) } }
            visitElement(annotation)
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
            if (symbol.isBound) {
                ((symbol.owner as IrDeclaration).getPackageFragment() as? IrFile)?.toReference()
                        ?.let { addReferencedFile(it) }
                return
            }

            // A private declaration can't come from another file.
            val signature = symbol.signature?.takeIf { it.isPubliclyVisible } ?: return
            val topLevelSignature = signature.topLevelSignature() as? IdSignature.CommonSignature ?: return
            when (val declarer = findDeclarer(topLevelSignature)) {
                Declarer.Nobody -> unresolvedSignatures.add(topLevelSignature)
                Declarer.Untracked -> Unit
                is Declarer.File -> addReferencedFile(declarer.reference)
            }
        }

        private fun addReferencedFile(reference: IrDependencies.FileReference) {
            if (reference != referenceOnSelf) // Skip loops.
                referencedFiles.add(reference)
        }
    }
}
