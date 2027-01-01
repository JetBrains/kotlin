/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.wasm.dce

import org.jetbrains.kotlin.backend.wasm.WasmBackendContext
import org.jetbrains.kotlin.backend.wasm.ir2wasm.forEachEffectiveValueParameters
import org.jetbrains.kotlin.backend.wasm.ir2wasm.getRuntimeClass
import org.jetbrains.kotlin.backend.wasm.ir2wasm.isBuiltInWasmRefType
import org.jetbrains.kotlin.backend.wasm.ir2wasm.isExported
import org.jetbrains.kotlin.backend.wasm.lower.WasmCallableReferenceLowering.Companion.STATIC_FUNCTION_REFERENCE
import org.jetbrains.kotlin.backend.wasm.utils.getWasmArrayAnnotation
import org.jetbrains.kotlin.backend.wasm.utils.getWasmOpAnnotation
import org.jetbrains.kotlin.backend.wasm.utils.hasWasmNoOpCastAnnotation
import org.jetbrains.kotlin.backend.wasm.utils.hasWasmPrimitiveConstructorAnnotation
import org.jetbrains.kotlin.ir.backend.js.dce.UsefulDeclarationProcessor
import org.jetbrains.kotlin.ir.backend.js.objectGetInstanceFunction
import org.jetbrains.kotlin.ir.backend.js.utils.associatedObject
import org.jetbrains.kotlin.ir.backend.js.utils.isObjectInstanceField
import org.jetbrains.kotlin.ir.backend.js.utils.realOverrideTarget
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.utils.addToStdlib.firstIsInstanceOrNull

internal class WasmUsefulDeclarationProcessor(
    override val context: WasmBackendContext,
    printReachabilityInfo: Boolean,
    dumpReachabilityInfoToFile: String?,
) : UsefulDeclarationProcessor(printReachabilityInfo, removeUnusedAssociatedObjects = false, dumpReachabilityInfoToFile) {

    override val bodyVisitor: BodyVisitorBase = object : BodyVisitorBase() {
        override fun visitConst(expression: IrConst, data: IrDeclaration) = when (expression.kind) {
            is IrConstKind.Null -> expression.type.enqueueType(data, "expression type")
            is IrConstKind.String -> {
                context.wasmSymbols.createString.owner.enqueue(
                    data, "String literal construction"
                )
            }
            else -> Unit
        }

        override fun visitVariable(declaration: IrVariable, data: IrDeclaration) {
            declaration.type.enqueueType(data, "local variable type")
            super.visitVariable(declaration, data)
        }

        override fun visitVararg(expression: IrVararg, data: IrDeclaration) {
            expression.type.getClass()!!
                .constructors
                .firstOrNull { it.hasWasmPrimitiveConstructorAnnotation() }
                ?.enqueue(data, "implicit vararg constructor")
            super.visitVararg(expression, data)
        }

        override fun visitGetField(expression: IrGetField, data: IrDeclaration) {
            val field = expression.symbol.owner

            if (field.isObjectInstanceField()) {
                field.type.classOrFail.owner.primaryConstructor?.enqueue(field, "object lazy initialization")
            }

            if (field.origin == STATIC_FUNCTION_REFERENCE) {
                val initializer = context.fileContexts.getValue(field.file).staticFunctionReferenceInitializers[field]
                initializer?.accept(this, data)
            }

            super.visitGetField(expression, data)
        }

        private fun tryToProcessIntrinsicCall(from: IrDeclaration, call: IrCall): Boolean = when (call.symbol) {
            context.wasmSymbols.unboxIntrinsic -> {
                val fromType = call.typeArguments[0]
                if (fromType != null && !fromType.isNothing() && !fromType.isNullableNothing()) {
                    val backingField = call.typeArguments[1]
                        ?.let { context.inlineClassesUtils.getInlinedClass(it) }
                        ?.let { getInlineClassBackingField(it) }
                    backingField?.enqueue(from, "backing inline class field for unboxIntrinsic")
                }
                true
            }

            context.wasmSymbols.wasmGetTypeRtti,
            context.wasmSymbols.wasmTypeId,
            context.wasmSymbols.refCastNull,
            context.wasmSymbols.refTest,
            context.wasmSymbols.wasmArrayCopy -> {
                call.typeArguments[0]?.enqueueRuntimeClassOrAny(from, "intrinsic ${call.symbol.owner.name}")
                true
            }
            context.wasmSymbols.coroutinesStackSwitchingIntrinsics?.suspendFunction0ToContref,
            context.wasmSymbols.coroutinesStackSwitchingIntrinsics?.suspendFunction1ToContref,
            context.wasmSymbols.coroutinesStackSwitchingIntrinsics?.suspendFunction2ToContref -> {
                val arity = call.arguments.size - 2
                context.irBuiltIns.suspendFunctionN(arity)
                    .getSimpleFunction("invoke")!!
                    .owner.enqueue(from, "suspend invoke")
                true
            }
            context.wasmSymbols.boxIntrinsic -> {
                val type = call.typeArguments[0]!!
                val getOrBox = context.wasmSymbols.getOrBoxForPrimitives[type]
                getOrBox?.owner?.let { it.enqueue(from, "intrinsic ${it.name}") }
                val cacheInitializer = when (type) {
                    context.irBuiltIns.byteType -> context.wasmSymbols.initializeBoxedBytesCache
                    context.irBuiltIns.shortType -> context.wasmSymbols.initializeBoxedShortsCache
                    context.irBuiltIns.intType -> context.wasmSymbols.initializeBoxedIntsCache
                    context.irBuiltIns.longType -> context.wasmSymbols.initializeBoxedLongsCache
                    context.irBuiltIns.charType -> context.wasmSymbols.initializeBoxedCharsCache
                    else -> null
                }
                cacheInitializer?.owner?.enqueue(from, "boxed values cache initializer")
                type.enqueueRuntimeClassOrAny(from, "intrinsic boxIntrinsic")
                true
            }
            context.wasmSymbols.createBoxIntrinsic -> {
                context.irBuiltIns.booleanType.enqueueRuntimeClassOrAny(from, "intrinsic boxPrimitive")
                val type = call.typeArguments[0]!!
                type.enqueueRuntimeClassOrAny(from, "intrinsic boxPrimitive")
                true
            }
            else -> false
        }

        override fun visitRawFunctionReference(expression: IrRawFunctionReference, data: IrDeclaration) {
            super.visitRawFunctionReference(expression, data)
            val function: IrFunction = expression.symbol.owner.realOverrideTarget
            function.enqueue(data, "method functional reference")
            if (function is IrSimpleFunction && function.isOverridable) {
                val klass = function.parentAsClass
                if (klass.isInterface) {
                    klass.enqueue(data, "receiver class")
                }
            }
        }

        override fun visitCall(expression: IrCall, data: IrDeclaration) {
            super.visitCall(expression, data)

            val function: IrFunction = expression.symbol.owner.realOverrideTarget

            if (tryToProcessIntrinsicCall(data, expression)) return
            if (function.hasWasmNoOpCastAnnotation()) return
            if (function.getWasmOpAnnotation() != null) return

            if (function == context.wasmSymbols.tryGetAssociatedObject.owner) {
                context.wasmSymbols.registerModuleDescriptor.owner
                    .enqueue(function, "Module descriptor is a part of AO runtime")
            }

            val isSuperCall = expression.superQualifierSymbol != null
            if (function is IrSimpleFunction && function.isOverridable && !isSuperCall) {
                val klass = function.parentAsClass
                if (klass.isInterface) {
                    klass.enqueue(data, "receiver class")
                }
                function.enqueue(data, "method call")
            }
        }
    }

    override fun handleAssociatedObjects() {
        for (klass in classesWithObjectAssociations) {
            if (removeUnusedAssociatedObjects && !klass.isReachable()) continue

            for (annotation in klass.annotations) {
                val annotationClass = annotation.classSymbol.owner
                if (removeUnusedAssociatedObjects && !annotationClass.isReachable()) continue

                annotation.associatedObject()?.objectGetInstanceFunction?.enqueue(klass, "associated object factory")
            }
        }
    }

    private fun IrType.getInlinedValueTypeIfAny(): IrType? = when (this) {
        context.irBuiltIns.booleanType,
        context.irBuiltIns.byteType,
        context.irBuiltIns.shortType,
        context.irBuiltIns.charType,
        context.irBuiltIns.intType,
        context.irBuiltIns.longType,
        context.irBuiltIns.floatType,
        context.irBuiltIns.doubleType,
        context.irBuiltIns.nothingType,
        context.irBuiltIns.nothingNType,
        context.wasmSymbols.voidType -> null
        else -> when {
            isBuiltInWasmRefType(this) -> null
            erasedUpperBound.isExternal -> null
            else -> when (val ic = context.inlineClassesUtils.getInlinedClass(this)) {
                null -> this
                else -> context.inlineClassesUtils.getInlineClassUnderlyingType(ic).getInlinedValueTypeIfAny()
            }
        }
    }

    private fun IrType.enqueueRuntimeClassOrAny(from: IrDeclaration, info: String): Unit =
        this.getRuntimeClass(context.irBuiltIns).enqueue(from, info, isContagious = false)

    private fun IrType.enqueueType(from: IrDeclaration, info: String) {
        getInlinedValueTypeIfAny()
            ?.enqueueRuntimeClassOrAny(from, info)
    }

    private fun IrDeclaration.enqueueParentClass() {
        parentClassOrNull?.enqueue(this, "parent class", isContagious = false)
    }

    override fun processField(irField: IrField) {
        super.processField(irField)
        irField.enqueueParentClass()
        irField.type.enqueueType(irField, "field types")
    }

    override fun processClass(irClass: IrClass) {
        super.processClass(irClass)

        irClass.getWasmArrayAnnotation()?.type
            ?.enqueueType(irClass, "array type for wasm array annotated")

        if (context.inlineClassesUtils.isClassInlineLike(irClass)) {
            irClass.declarations
                .firstIsInstanceOrNull<IrConstructor>()
                ?.takeIf { it.isPrimary }
                ?.enqueue(irClass, "inline class primary ctor")
        }
    }

    private fun IrValueParameter.enqueueValueParameterType(from: IrDeclaration) {
        if (context.inlineClassesUtils.shouldValueParameterBeBoxed(this)) {
            type.enqueueRuntimeClassOrAny(from, "function ValueParameterType")
        } else {
            type.enqueueType(from, "function ValueParameterType")
        }
    }

    private fun processIrFunction(irFunction: IrFunction) {
        if (irFunction.isFakeOverride) return

        val isIntrinsic = irFunction.hasWasmNoOpCastAnnotation() || irFunction.getWasmOpAnnotation() != null
        if (isIntrinsic) return

        irFunction.forEachEffectiveValueParameters { it.enqueueValueParameterType(irFunction) }
        irFunction.returnType.enqueueType(irFunction, "function return type")
    }

    override fun processSimpleFunction(irFunction: IrSimpleFunction) {
        super.processSimpleFunction(irFunction)
        irFunction.enqueueParentClass()
        processIrFunction(irFunction)
    }

    override fun processConstructor(irConstructor: IrConstructor) {
        super.processConstructor(irConstructor)
        val constructedClass = irConstructor.constructedClass
        if (!context.inlineClassesUtils.isClassInlineLike(constructedClass)) {
            processIrFunction(irConstructor)
        }

        // Primitive constructors has no body, since that such constructors implicitly initialize all fields, so we have to preserve them
        if (irConstructor.hasWasmPrimitiveConstructorAnnotation()) {
            constructedClass.declarations.forEach { declaration ->
                if (declaration is IrField) {
                    declaration.enqueue(constructedClass, "preserve all fields for primitive constructors")
                }
            }
        }
    }

    override fun isExported(declaration: IrDeclaration): Boolean = (declaration is IrFunction && declaration.isExported())
}
