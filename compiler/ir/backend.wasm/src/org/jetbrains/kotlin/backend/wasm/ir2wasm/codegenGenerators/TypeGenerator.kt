/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.wasm.ir2wasm

import org.jetbrains.kotlin.backend.wasm.WasmBackendContext
import org.jetbrains.kotlin.backend.wasm.utils.getWasmArrayAnnotation
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrBuiltIns
import org.jetbrains.kotlin.ir.backend.js.utils.findUnitGetInstanceFunction
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.wasm.ir.*

class TypeGenerator(
    private val backendContext: WasmBackendContext,
    private val typeCodegenContext: WasmTypeCodegenContext,
    private val wasmModuleTypeTransformer: WasmModuleTypeTransformer,
    private val wasmModuleMetadataCache: WasmModuleMetadataCache,
) {
    private val irBuiltIns: IrBuiltIns = backendContext.irBuiltIns
    private val unitGetInstanceFunction: IrSimpleFunction by lazy { backendContext.findUnitGetInstanceFunction() }
    private val unitPrimaryConstructor: IrConstructor? by lazy { backendContext.irBuiltIns.unitClass.owner.primaryConstructor }

    fun generateFunctionType(declaration: IrFunction) {
        val parameterTypes = mutableListOf<WasmType>()
        declaration.forEachEffectiveValueParameters {
            parameterTypes.add(wasmModuleTypeTransformer.transformValueParameterType(it))
        }

        // Generate function type
        val resultType = when (declaration) {
            // Unit$getInstance returns true Unit reference instead of "void"
            unitGetInstanceFunction, unitPrimaryConstructor -> wasmModuleTypeTransformer.transformType(declaration.returnType)
            else -> wasmModuleTypeTransformer.transformResultType(declaration.returnType)
        }

        val wasmFunctionType =
            WasmFunctionType(
                parameterTypes = parameterTypes,
                resultTypes = listOfNotNull(resultType)
            )

        typeCodegenContext.defineFunctionType(declaration.symbol, wasmFunctionType)
    }

    fun generateClassTypes(declaration: IrClass) {
        val symbol = declaration.symbol

        // Handle arrays
        declaration.getWasmArrayAnnotation()?.let { wasmArrayAnnotation ->
            val nameStr = declaration.fqNameWhenAvailable.toString()
            val wasmArrayDeclaration = WasmArrayDeclaration(
                nameStr,
                WasmStructFieldDeclaration(
                    name = "field",
                    type = wasmModuleTypeTransformer.transformFieldType(wasmArrayAnnotation.type),
                    isMutable = wasmArrayAnnotation.isMutable
                )
            )

            typeCodegenContext.defineGcType(symbol, wasmArrayDeclaration)
            return
        }

        val nameStr = declaration.fqNameWhenAvailable.toString()

        if (declaration.isInterface) {
            val vtableStruct = createVirtualTableStruct(
                methods = wasmModuleMetadataCache.getInterfaceMetadata(symbol).methods,
                name = "<classITable>",
                isFinal = true,
                generateSpecialITableField = false,
                generateRuntimeInfoFields = false,
            )
            typeCodegenContext.defineVTableGcType(symbol, vtableStruct)
        } else {
            val metadata = wasmModuleMetadataCache.getClassMetadata(symbol)

            val vtableRefGcType = WasmRefType(typeCodegenContext.referenceVTableHeapType(symbol))
            val fields = mutableListOf<WasmStructFieldDeclaration>()
            // Implicit per-class runtime info reference: contains inlined RTTI fields,
            // the itable and the virtual method table (see createVirtualTableStruct).
            fields.add(WasmStructFieldDeclaration("runtimeInfo", vtableRefGcType, false))
            declaration.allFields(irBuiltIns).mapTo(fields) {
                WasmStructFieldDeclaration(
                    name = it.name.toString(),
                    type = wasmModuleTypeTransformer.transformFieldType(it.type),
                    isMutable = true
                )
            }

            val superClass = metadata.superClass
            val structType = WasmStructDeclaration(
                name = nameStr,
                fields = fields,
                superType = superClass?.let { typeCodegenContext.referenceHeapType(superClass.klass.symbol) },
                isFinal = declaration.modality == Modality.FINAL
            )
            typeCodegenContext.defineGcType(symbol, structType)

            createVTableType(metadata)
        }
    }

    private fun createRuntimeInfoStructFields(): List<WasmStructFieldDeclaration> {
        // RTTI fields are inlined into the runtime info struct.
        // The first 8 (10 on wasm-js) field indices must stay in sync with the RTTI_* field id
        // constants in BodyGenerator (some of them are also hardcoded in the stdlib, see
        // wasmGetRttiIntField usages in kotlin.wasm.internal.TypeInfo).
        val stringLiteralFunctionRef = WasmRefNullType(
            if (backendContext.isWasmJsTarget)
                Synthetics.FunctionHeapTypes.jsStringLiteralFunctionType
            else
                Synthetics.FunctionHeapTypes.stringLiteralFunctionType
        )

        val fields = mutableListOf(
            WasmStructFieldDeclaration("implementedIFaceIds", WasmRefNullType(Synthetics.HeapTypes.wasmLongArray), false),
            WasmStructFieldDeclaration(
                "superClassRuntimeInfo",
                WasmRefNullType(typeCodegenContext.referenceVTableHeapType(irBuiltIns.anyClass)),
                false
            ),
            WasmStructFieldDeclaration("packageNamePoolId", WasmI32, false),
            WasmStructFieldDeclaration("simpleNamePoolId", WasmI32, false),
            WasmStructFieldDeclaration("klassId", WasmI64, false),
            WasmStructFieldDeclaration("typeInfoFlag", WasmI32, false),
            WasmStructFieldDeclaration("qualifierStringLoader", stringLiteralFunctionRef, false),
            WasmStructFieldDeclaration("simpleNameStringLoader", stringLiteralFunctionRef, false),
        )

        if (backendContext.isWasmJsTarget) {
            fields.add(WasmStructFieldDeclaration("packageNameGlobal", WasmRefType(WasmHeapType.Simple.Extern), false))
            fields.add(WasmStructFieldDeclaration("simpleNameGlobal", WasmRefType(WasmHeapType.Simple.Extern), false))
        }

        return fields
    }

    private fun createVirtualTableStruct(
        methods: List<VirtualMethodMetadata>,
        name: String,
        superType: WasmHeapType.Type.VTableType? = null,
        isFinal: Boolean,
        generateSpecialITableField: Boolean,
        generateRuntimeInfoFields: Boolean,
    ): WasmStructDeclaration {
        val vtableFields = mutableListOf<WasmStructFieldDeclaration>()
        if (generateRuntimeInfoFields) {
            // Runtime info prefix: inlined RTTI fields + the itable.
            // Declared in every class runtime info struct, prefix-compatible with the superclass.
            vtableFields.addAll(createRuntimeInfoStructFields())
            vtableFields.add(
                WasmStructFieldDeclaration(
                    name = "itable",
                    type = WasmRefNullType(Synthetics.HeapTypes.wasmAnyArrayType),
                    isMutable = false
                )
            )
        }
        if (generateSpecialITableField) {
            val specialITableField = WasmStructFieldDeclaration(
                name = "<SpecialITable>",
                type = WasmRefNullType(Synthetics.HeapTypes.specialSlotITableType),
                isMutable = false
            )
            vtableFields.add(specialITableField)
        }

        methods.mapTo(vtableFields) {
            WasmStructFieldDeclaration(
                name = it.signature.name.asString(),
                type = WasmRefNullType(typeCodegenContext.referenceFunctionHeapType(it.function.symbol)),
                isMutable = false
            )
        }

        return WasmStructDeclaration(
            name = name,
            fields = vtableFields,
            superType = superType,
            isFinal = isFinal
        )
    }

    private fun createVTableType(metadata: ClassMetadata) {
        val klass = metadata.klass

        val vtableStruct = createVirtualTableStruct(
            metadata.virtualMethods,
            "<classVTable>",
            superType = metadata.superClass?.klass?.symbol?.let(typeCodegenContext::referenceVTableHeapType),
            isFinal = klass.modality == Modality.FINAL,
            generateSpecialITableField = true,
            generateRuntimeInfoFields = true,
        )
        typeCodegenContext.defineVTableGcType(metadata.klass.symbol, vtableStruct)
    }
}
