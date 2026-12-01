/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.lower

import org.jetbrains.kotlin.backend.common.serialization.SerializedIrFileFingerprint
import org.jetbrains.kotlin.backend.common.serialization.SerializedKlibFingerprint
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.konan.CacheSupport
import org.jetbrains.kotlin.backend.konan.DependenciesTracker
import org.jetbrains.kotlin.backend.konan.KonanFqNames
import org.jetbrains.kotlin.backend.konan.NativeGenerationState
import org.jetbrains.kotlin.backend.konan.serialization.InlineFunctionSerializer
import org.jetbrains.kotlin.backend.konan.isCalledFromExportedInlineFunction
import org.jetbrains.kotlin.backend.konan.isConstructedFromExportedInlineFunctions
import org.jetbrains.kotlin.backend.konan.serialization.KonanManglerIr
import org.jetbrains.kotlin.backend.konan.serialization.KonanPartialModuleDeserializer
import org.jetbrains.kotlin.backend.konan.serialization.SerializedEagerInitializedFile
import org.jetbrains.kotlin.backend.konan.serialization.SerializedFileReference
import org.jetbrains.kotlin.backend.konan.serialization.SerializedTrivialGetter
import org.jetbrains.kotlin.backend.konan.serialization.buildSerializedClassFields
import org.jetbrains.kotlin.ir.IrBasedFunctionFactory
import org.jetbrains.kotlin.ir.IrBasedFunctionFactory.Companion.isFunctionInterfaceFile
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.objcinterop.isExternalObjCClass
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrTypeVisitorVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.library.isNativeStdlib

internal class CacheInfoBuilder(
        private val generationState: NativeGenerationState,
        private val moduleDeserializer: KonanPartialModuleDeserializer,
        private val irModule: IrModuleFragment
) {
    fun build() {
        val perFile = generationState.config.producePerFileCache
        val trackTypeDependencies = perFile && !moduleDeserializer.klib.isNativeStdlib
        if (!perFile)
            generationState.klibHash = SerializedKlibFingerprint(moduleDeserializer.klib.path.toFile()).klibFingerprint
        irModule.files.forEach { irFile ->
            var hasEagerlyInitializedProperties = false

            irFile.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    element.acceptChildrenVoid(this)
                }

                override fun visitClass(declaration: IrClass) {
                    if (trackTypeDependencies && declaration.isValue) {
                        generationState.hasValueClass = true
                    }
                    declaration.acceptChildrenVoid(this)

                    if (!declaration.isInterface && !declaration.isOriginallyLocal
                            && declaration.isExported && declaration.origin != IrBasedFunctionFactory.classOrigin
                    ) {
                        val declaredFields = generationState.context.getLayoutBuilder(declaration).getDeclaredFields(generationState.llvm)
                        generationState.classFields.add(buildSerializedClassFields(declaration, declaredFields, moduleDeserializer))
                    }
                }

                override fun visitFunction(declaration: IrFunction) {
                    // Don't need to visit the children here: classes would be all local and wouldn't be handled anyway,
                    // as for functions - both their callees will be handled and inline bodies will be built for the top function.

                    if (!declaration.isFakeOverride && declaration.isInline && declaration.isExported) {
                        val inlineFunctionSerializer = InlineFunctionSerializer(moduleDeserializer)
                        generationState.inlineFunctionBodies.add(inlineFunctionSerializer.buildInlineFunctionReference(declaration))
                        trackCallees(declaration)
                    }
                }

                override fun visitProperty(declaration: IrProperty) {
                    declaration.acceptChildrenVoid(this)

                    if (declaration.parent == irFile
                            && declaration.hasAnnotation(KonanFqNames.eagerInitialization)
                    ) {
                        hasEagerlyInitializedProperties = true
                    }

                    // Record trivial getters of val properties so dependent compilations can rely on this fact
                    // without re-inspecting our IR (which may be bodiless for cached dependencies).
                    if (!declaration.isVar) {
                        val getter = declaration.getter
                        if (getter != null
                                && !getter.isFakeOverride
                                && getter.isExported
                                && getter.isTrivialGetter
                        ) {
                            val signature = getter.symbol.signature
                            if (signature != null) {
                                generationState.trivialGetters.add(
                                        SerializedTrivialGetter(SerializedFileReference(irFile), signature)
                                )
                            }
                        }
                    }
                }
            })

            if (hasEagerlyInitializedProperties)
                generationState.eagerInitializedFiles.add(SerializedEagerInitializedFile(SerializedFileReference(irFile)))

            if (perFile && !irFile.isFunctionInterfaceFile) {
                generationState.klibHash = SerializedIrFileFingerprint(moduleDeserializer.klib, moduleDeserializer.getKlibFileIndexOf(irFile)).fileFingerprint
                if (trackTypeDependencies) {
                    generationState.typeDependencies = collectTypeDependencies(irFile)
                }
            }
        }
    }

    private fun collectTypeDependencies(irFile: IrFile): List<DependenciesTracker.ResolvedDependency> {
        val visitedClasses = mutableSetOf<IrClassSymbol>()
        val referencedFiles = mutableSetOf<IrFile>()
        irFile.acceptVoid(object : IrTypeVisitorVoid() {
            override fun visitType(container: IrElement, type: IrType) {
                val symbol = type.classOrNull ?: return
                if (!symbol.isBound || !visitedClasses.add(symbol)) return
                val file = symbol.owner.fileOrNull ?: return
                if (file !== irFile) referencedFiles.add(file)
            }
        })

        // A class can change a function's ABI even when its type generates no reference to the class's symbols.
        return referencedFiles.groupBy { it.module.kotlinLibrary }.mapNotNull { [library, files] ->
            if (library == null || library.isNativeStdlib) return@mapNotNull null
            val dependencies = files.map { file ->
                DependenciesTracker.FileDependency(CacheSupport.cacheFileId(file.packageFqName.asString(), file.path))
            }
            DependenciesTracker.ResolvedDependency.certainFiles(library, dependencies)
        }
    }

    private val IrDeclaration.isExported
        get() = with(KonanManglerIr) { isExported(compatibleMode = moduleDeserializer.compatibilityMode.legacySignaturesForPrivateAndLocalDeclarations) }

    private val visitedInlineFunctions = mutableSetOf<IrFunction>()

    private fun trackCallees(irFunction: IrFunction) {
        if (irFunction in visitedInlineFunctions) return
        visitedInlineFunctions += irFunction

        irFunction.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                element.acceptChildrenVoid(this)
            }

            private fun processFunction(function: IrFunction) {
                if (generationState.context.moduleDeserializerProvider.getDeserializerOrNull(function) == null) {
                    function.isCalledFromExportedInlineFunction = true
                    (function as? IrConstructor)?.constructedClass?.isConstructedFromExportedInlineFunctions = true
                    if (function.isInline && !function.isExported) {
                        // An exported inline function calls a non-exported inline function:
                        // should track its callees as well as it won't be handled by the main visitor.
                        trackCallees(function)
                    }
                }
            }

            override fun visitGetObjectValue(expression: IrGetObjectValue) {
                expression.acceptChildrenVoid(this)
                val singleton = expression.symbol.owner
                val isExternalObjCCompanion = singleton.isCompanion && (singleton.parent as IrClass).isExternalObjCClass()
                if (!isExternalObjCCompanion) {
                    processFunction(generationState.context.getObjectClassInstanceFunction(singleton))
                }
            }

            override fun visitGetEnumValue(expression: IrGetEnumValue) {
                expression.acceptChildrenVoid(this)

                processFunction(generationState.context.enumsSupport.getValueGetter(expression.symbol.owner.parentAsClass))
            }

            override fun visitCall(expression: IrCall) {
                expression.acceptChildrenVoid(this)

                processFunction(expression.symbol.owner)
            }

            override fun visitConstructorCall(expression: IrConstructorCall) {
                expression.acceptChildrenVoid(this)

                processFunction(expression.symbol.owner)
            }

            override fun visitFunctionReference(expression: IrFunctionReference) {
                expression.acceptChildrenVoid(this)

                processFunction(expression.symbol.owner)
            }

            override fun visitPropertyReference(expression: IrPropertyReference) {
                expression.acceptChildrenVoid(this)

                expression.getter?.owner?.let { processFunction(it) }
                expression.setter?.owner?.let { processFunction(it) }
            }
        })
    }
}
