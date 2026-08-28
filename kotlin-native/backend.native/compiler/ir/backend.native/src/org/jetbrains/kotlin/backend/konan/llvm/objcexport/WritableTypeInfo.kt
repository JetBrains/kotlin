/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.konan.llvm.objcexport

import llvm.LLVMLinkage
import llvm.LLVMTypeRef
import org.jetbrains.kotlin.backend.konan.llvm.CodeGenerator
import org.jetbrains.kotlin.backend.konan.llvm.ConstPointer
import org.jetbrains.kotlin.backend.konan.llvm.ConstValue
import org.jetbrains.kotlin.backend.konan.llvm.ContextUtils
import org.jetbrains.kotlin.backend.konan.llvm.StaticData
import org.jetbrains.kotlin.backend.konan.llvm.Struct
import org.jetbrains.kotlin.backend.konan.llvm.isExported
import org.jetbrains.kotlin.backend.konan.llvm.llvmType
import org.jetbrains.kotlin.backend.konan.llvm.objc.isBoundToObjCNameInCaches
import org.jetbrains.kotlin.backend.konan.llvm.replaceExternalWeakOrCommonGlobal
import org.jetbrains.kotlin.backend.konan.llvm.toTypeString
import org.jetbrains.kotlin.backend.konan.llvm.writableTypeInfoSymbolName
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.util.isInterface
import org.jetbrains.kotlin.ir.util.kotlinFqName

internal sealed interface WritableTypeInfoPointer : ConstPointer

private class FixedWritableTypeInfo(global: StaticData.Global) : WritableTypeInfoPointer, ConstPointer by global.pointer

private class OverridableWritableTypeInfo(private val global: StaticData.Global) : WritableTypeInfoPointer, ConstPointer by global.pointer {
    private var replaced = false

    fun canReplace(): Boolean = !replaced

    fun tryReplaceWith(value: ConstValue): Boolean {
        if (replaced) {
            return false
        }
        replaced = true
        global.setLinkage(LLVMLinkage.LLVMExternalLinkage)
        global.setInitializer(value)
        return true
    }
}

/**
 * Generate [WritableTypeInfoPointer] for [irClass] synthetic interface.
 */
internal fun ContextUtils.generateWritableTypeInfoForSyntheticInterface(irClass: IrClass): WritableTypeInfoPointer? = runtime.writableTypeInfoType?.let { type ->
    require(irClass.isInterface)

    FixedWritableTypeInfo(staticData.createGlobal(type, "").apply {
        setZeroInitializer()
    })
}

/**
 * Generate [WritableTypeInfoPointer] for [irClass] class.
 * If [irClass] is exported, its [WritableTypeInfoPointer] can later be overridden once.
 */
internal fun ContextUtils.generateWritableTypeInfoForClass(irClass: IrClass): WritableTypeInfoPointer? = runtime.writableTypeInfoType?.let { type ->
    if (!irClass.isExported) {
        // If the class not exported, its WritableTypeInfo cannot be replaced
        FixedWritableTypeInfo(staticData.createGlobal(type, "").apply {
            setZeroInitializer()
        })
    } else {
        OverridableWritableTypeInfo(staticData.createGlobal(type, irClass.writableTypeInfoSymbolName, isExported = true).apply {
            setLinkage(LLVMLinkage.LLVMCommonLinkage) // Allows to be replaced by other bitcode module.
            setZeroInitializer()
        })
    }
}

internal class WritableTypeInfoOverrideError(val irClass: IrClass, val reason: Reason) : IllegalStateException("Cannot override WritableTypeInfo for ${irClass.kotlinFqName}: $reason") {
    enum class Reason {
        NON_OVERRIDABLE,
        ALREADY_OVERRIDDEN,
    }
}

/**
 * @throws WritableTypeInfoOverrideError if [convertToRetained] cannot be bound to [irClass]
 */
internal fun CodeGenerator.bindObjCExportConvertToRetained(
        irClass: IrClass,
        convertToRetained: ConstPointer,
) = setWritableTypeInfo(
        irClass,
        buildWritableTypeInfoValue(
                convertToRetained = convertToRetained,
                objCClass = null,
                typeAdapter = null,
        )
)

/**
 * @throws WritableTypeInfoOverrideError if [typeAdapter] cannot be bound to [irClass]
 */
internal fun CodeGenerator.bindObjCExportTypeAdapterTo(
        irClass: IrClass,
        typeAdapter: ConstPointer,
        convertToRetained: ConstPointer? = null,
) = setWritableTypeInfo(
        irClass,
        buildWritableTypeInfoValue(
                convertToRetained = convertToRetained,
                objCClass = null,
                typeAdapter = typeAdapter,
        )
)

/**
 * Return `true` if type info hasn't already been bound for [irClass].
 * If `false` is returned, calling one of the bind functions would fail.
 */
internal fun CodeGenerator.canBindTypeInfo(irClass: IrClass): Boolean {
    if (isExternal(irClass)) {
        return staticData.getGlobal(irClass.writableTypeInfoSymbolName) == null && !isBoundToObjCNameInCaches(irClass)
    } else {
        val writeableTypeInfoGlobal = generationState.llvmDeclarations.forClass(irClass).writableTypeInfoGlobal
        return writeableTypeInfoGlobal is OverridableWritableTypeInfo && writeableTypeInfoGlobal.canReplace()
    }
}

private fun CodeGenerator.setWritableTypeInfo(
        irClass: IrClass,
        writableTypeInfoValue: Struct,
) {
    if (isExternal(irClass)) {
        // A split build reuses metadata from the host or another cached module.
        // Therefore, an external class already has a WritableTypeInfo.
        // Defining it again in this module would create conflicting global symbols.
        if (context.config.isUsingSplitCompilationScheme) return

        // Note: this global replaces the external one with common linkage.
        replaceExternalWeakOrCommonGlobal(
                irClass.writableTypeInfoSymbolName,
                writableTypeInfoValue,
                irClass
        )
    } else {
        val writeableTypeInfoGlobal = generationState.llvmDeclarations.forClass(irClass).writableTypeInfoGlobal
        if (writeableTypeInfoGlobal !is OverridableWritableTypeInfo) {
            throw WritableTypeInfoOverrideError(irClass, WritableTypeInfoOverrideError.Reason.NON_OVERRIDABLE)
        }
        if (!writeableTypeInfoGlobal.tryReplaceWith(writableTypeInfoValue)) {
            throw WritableTypeInfoOverrideError(irClass, WritableTypeInfoOverrideError.Reason.ALREADY_OVERRIDDEN)
        }
    }
}

internal fun buildWritableTypeInfoValue(
        writableTypeInfoType: LLVMTypeRef,
        typeInfoObjCExportAddition: LLVMTypeRef,
        convertToRetained: ConstPointer?,
        objCClass: ConstPointer? = null,
        swiftClass: ConstPointer? = null,
        typeAdapter: ConstPointer? = null,
        llvmPointerType: LLVMTypeRef
): Struct {
    if (convertToRetained != null) {
        assert(convertToRetained.llvmType == llvmPointerType) {
            "Expected: ${llvmPointerType.toTypeString()}, found: ${convertToRetained.llvmType.toTypeString()}"
        }
    }

    val objCExportAddition = Struct(
            typeInfoObjCExportAddition,
            convertToRetained,
            objCClass,
            swiftClass,
            typeAdapter
    )

    return Struct(writableTypeInfoType, objCExportAddition)
}

private fun CodeGenerator.buildWritableTypeInfoValue(
        convertToRetained: ConstPointer?,
        objCClass: ConstPointer?,
        swiftClass: ConstPointer? = null,
        typeAdapter: ConstPointer?
): Struct = buildWritableTypeInfoValue(
        writableTypeInfoType = runtime.writableTypeInfoType!!,
        typeInfoObjCExportAddition = runtime.typeInfoObjCExportAddition,
        convertToRetained = convertToRetained,
        objCClass = objCClass,
        swiftClass = swiftClass,
        typeAdapter = typeAdapter,
        llvmPointerType = llvm.pointerType
)
