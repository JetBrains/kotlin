/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.lower

import org.jetbrains.kotlin.backend.common.serialization.SerializedIrFileFingerprint
import org.jetbrains.kotlin.backend.common.serialization.SerializedKlibFingerprint
import org.jetbrains.kotlin.backend.konan.KonanFqNames
import org.jetbrains.kotlin.backend.konan.NativeGenerationState
import org.jetbrains.kotlin.backend.konan.serialization.KonanManglerIr
import org.jetbrains.kotlin.backend.konan.serialization.KonanPartialModuleDeserializer
import org.jetbrains.kotlin.backend.konan.serialization.SerializedEagerInitializedFile
import org.jetbrains.kotlin.backend.konan.serialization.SerializedFileReference
import org.jetbrains.kotlin.backend.konan.serialization.SerializedRawValGetter
import org.jetbrains.kotlin.backend.konan.serialization.buildSerializedClassInfo
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.ir.IrBasedFunctionFactory
import org.jetbrains.kotlin.ir.IrBasedFunctionFactory.Companion.isFunctionInterfaceFile
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

private fun IrDeclarationWithVisibility.isExportedFromCompilerCache(moduleDeserializer: KonanPartialModuleDeserializer): Boolean {
    if (Visibilities.isPrivate(visibility.delegate)) {
        return false // Private declarations are not visible outside the compiler cache
    }
    return with(KonanManglerIr) {
        isExported(compatibleMode = moduleDeserializer.compatibilityMode.legacySignaturesForPrivateAndLocalDeclarations)
    }
}

/**
 * Cache information built before the lowerings are run:
 * * `klibHash`
 * * `inlineFunctionBodies`
 * * `rawValGetters`
 *
 * **NOTE**: some optimizations/lowerings may require information built before lowerings, some after lowerings (and others even at some mid-point);
 *           care must be taken, when selecting, when to save the information.
 *
 * @see PostLoweringsCacheInfoBuilder
 */
internal class PreLoweringsCacheInfoBuilder(
        private val generationState: NativeGenerationState,
        private val moduleDeserializer: KonanPartialModuleDeserializer,
        private val irModule: IrModuleFragment
) {
    fun build() {
        if (!generationState.config.producePerFileCache)
            generationState.klibHash = SerializedKlibFingerprint(moduleDeserializer.klib.path.toFile()).klibFingerprint
        irModule.files.forEach { irFile ->
            irFile.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    element.acceptChildrenVoid(this)
                }

                override fun visitProperty(declaration: IrProperty) {
                    declaration.acceptChildrenVoid(this)

                    val getter = declaration.getter
                    if (getter != null
                            && !getter.isFakeOverride
                            && getter.isExportedFromCompilerCache(moduleDeserializer)
                            && generationState.context.isRawValGetter(getter)) {
                        val signature = getter.symbol.signature
                        if (signature != null) {
                            generationState.rawValGetters.add(
                                    SerializedRawValGetter(SerializedFileReference(irFile), signature)
                            )
                        }
                    }
                }
            })

            if (generationState.config.producePerFileCache && !irFile.isFunctionInterfaceFile)
                generationState.klibHash = SerializedIrFileFingerprint(moduleDeserializer.klib, moduleDeserializer.getKlibFileIndexOf(irFile)).fileFingerprint
        }
    }
}

/**
 * Cache information built after the lowerings are run:
 * * `classInfos` (class layout and static initializers)
 * * `eagerInitializedFiles`
 *
 * **NOTE**: some optimizations/lowerings may require information built before lowerings, some after lowerings (and others even at some mid-point);
 *           care must be taken, when selecting, when to save the information.
 *
 * @see PreLoweringsCacheInfoBuilder
 */
internal class PostLoweringsCacheInfoBuilder(
        private val generationState: NativeGenerationState,
        private val moduleDeserializer: KonanPartialModuleDeserializer,
        private val irModule: IrModuleFragment
) {
    fun build() {
        irModule.files.forEach { irFile ->
            var hasEagerlyInitializedProperties = false

            irFile.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    element.acceptChildrenVoid(this)
                }

                override fun visitClass(declaration: IrClass) {
                    declaration.acceptChildrenVoid(this)

                    if (declaration.isOriginallyLocal) return
                    if (!declaration.isExportedFromCompilerCache(moduleDeserializer)) return
                    if (declaration.origin == IrBasedFunctionFactory.classOrigin) return

                    val declaredFields = if (declaration.isInterface) {
                        null
                    } else {
                        generationState.context.getLayoutBuilder(declaration).getDeclaredFields(generationState.llvm)
                    }
                    val initFlags = generationState.context.getClassInitFlags(declaration)
                    generationState.classInfos.add(buildSerializedClassInfo(declaration, declaredFields, initFlags, moduleDeserializer))
                }

                override fun visitProperty(declaration: IrProperty) {
                    declaration.acceptChildrenVoid(this)

                    if (declaration.parent == irFile
                            && declaration.hasAnnotation(KonanFqNames.eagerInitialization)
                    ) {
                        hasEagerlyInitializedProperties = true
                    }
                }
            })

            if (hasEagerlyInitializedProperties)
                generationState.eagerInitializedFiles.add(SerializedEagerInitializedFile(SerializedFileReference(irFile)))
        }
    }
}
