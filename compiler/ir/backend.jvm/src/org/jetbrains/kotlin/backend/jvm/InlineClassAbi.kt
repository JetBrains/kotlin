/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.ir.util.erasedUpperBound
import org.jetbrains.kotlin.backend.jvm.ir.isInlineClassType
import org.jetbrains.kotlin.backend.jvm.ir.suspendFunctionOriginal
import org.jetbrains.kotlin.backend.jvm.mapping.IrTypeMapper
import org.jetbrains.kotlin.builtins.StandardNames
import org.jetbrains.kotlin.codegen.state.InfoForMangling
import org.jetbrains.kotlin.codegen.state.collectFunctionSignatureForManglingSuffix
import org.jetbrains.kotlin.codegen.state.md5base64
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.name.FqNameUnsafe
import org.jetbrains.kotlin.name.Name

object InlineClassAbi {
    /**
     * Returns a mangled name for a function taking inline class or union type arguments
     * to avoid clashes between overloaded methods.
     */
    fun mangledNameFor(
        irFunction: IrFunction,
        typeMapper: IrTypeMapper,
        mangleReturnTypes: Boolean,
        useOldInlineClassMangleRules: Boolean,
    ): Name {
        if (irFunction is IrConstructor) {
            // Note that we might drop this convention and use standard mangling for constructors too, see KT-37186.
            assert(irFunction.constructedClass.valueClassKind is IrValueClassKind.Inline) {
                "Should not mangle names of non-inline class constructors: ${irFunction.render()}"
            }
            return Name.identifier("constructor-impl")
        }

        val suffix = hashSuffix(irFunction, typeMapper, mangleReturnTypes, useOldInlineClassMangleRules)
        if (suffix == null &&
            ((irFunction.parent as? IrClass)?.valueClassKind !is IrValueClassKind.Inline ||
                    irFunction.origin == IrDeclarationOrigin.IR_BUILTINS_STUB)
        ) {
            return irFunction.name
        }

        val base = when {
            irFunction.isGetter ->
                JvmAbi.getterName(irFunction.propertyName.asString())
            irFunction.isSetter ->
                JvmAbi.setterName(irFunction.propertyName.asString())
            irFunction.name.isSpecial ->
                error("Unhandled special name in mangledNameFor: ${irFunction.name}")
            else ->
                irFunction.name.asString()
        }

        return Name.identifier("$base-${suffix ?: "impl"}")
    }

    fun hashSuffix(
        irFunction: IrFunction,
        typeMapper: IrTypeMapper,
        mangleReturnTypes: Boolean,
        useOldInlineClassMangleRules: Boolean,
    ): String? {
        val forInlineClasses = computeInlineClassSignatureForMangling(
            useOldInlineClassMangleRules,
            irFunction.nonDispatchParameters.map { it.type },
            irFunction.returnType.takeIf { mangleReturnTypes && irFunction.hasInlineClassMangledReturnType },
            irFunction.isSuspend,
        )

        val forUnionTypes = irFunction.computeUnionTypeSignatureForMangling(
            typeMapper,
            mangleReturnTypes,
        )

        return when {
            forInlineClasses == null && forUnionTypes == null -> null
            forInlineClasses != null && forUnionTypes == null -> md5base64(forInlineClasses)
            else -> md5base64(buildString {
                if (forInlineClasses != null) append("IC:$forInlineClasses\n")
                if (forUnionTypes != null) append("U:$forUnionTypes\n")
            })
        }
    }

    private fun computeInlineClassSignatureForMangling(
        useOldMangleRules: Boolean,
        valueParameters: List<IrType>,
        returnType: IrType?,
        addContinuation: Boolean,
    ): String? =
        collectFunctionSignatureForManglingSuffix(
            useOldMangleRules,
            valueParameters.any { it.requiresInlineClassMangling },
            // The JVM backend computes mangled names after creating suspend function views, but before default argument
            // stub insertion. It would be nice if this part of the continuation lowering happened earlier in the pipeline.
            // TODO: Move suspend function view creation before JvmInlineClassLowering.
            if (addContinuation)
                valueParameters.map { it.asInfoForMangling() } +
                        InfoForMangling(FqNameUnsafe("kotlin.coroutines.Continuation"), isValue = false, isNullable = false)
            else
                valueParameters.map { it.asInfoForMangling() },
            returnType?.asInfoForMangling()
        )

    private fun IrType.asInfoForMangling(): InfoForMangling =
        InfoForMangling(
            erasedUpperBound.fqNameWhenAvailable!!.toUnsafe(),
            isValue = isInlineClassType(),
            isNullable = isNullable()
        )

    private val IrFunction.propertyName: Name
        get() = (this as IrSimpleFunction).correspondingPropertySymbol!!.owner.name
}

fun IrType.getRequiresMangling(): Boolean =
    isUnion || requiresInlineClassMangling

private val IrType.requiresInlineClassMangling: Boolean
    get() {
        val irClass = erasedUpperBound
        return irClass.valueClassKind is IrValueClassKind.Inline && !irClass.isClassWithFqName(StandardNames.RESULT_FQ_NAME)
    }

fun IrFunction.hasMangledParameters(): Boolean =
    (dispatchReceiverParameter != null && parentAsClass.valueClassKind is IrValueClassKind.Inline) ||
            nonDispatchParameters.any { it.type.getRequiresMangling() } ||
            (this is IrConstructor && constructedClass.valueClassKind is IrValueClassKind.Inline)

val IrFunction.hasMangledReturnType: Boolean
    get() = returnTypeForMangling != null

private val IrFunction.hasInlineClassMangledReturnType: Boolean
    get() = returnType.isInlineClassType() && parentClassOrNull?.isFileClass != true

val IrFunction.returnTypeForMangling: IrType?
    get() = when {
        hasInlineClassMangledReturnType -> returnType
        suspendFunctionOriginal().returnType.isUnion -> suspendFunctionOriginal().returnType
        else -> null
    }

val IrClass.inlineClassPropertyName: Name
    get() = (inlineClassRepresentation ?: error("Not an inline class: ${render()}")).underlyingPropertyName

val IrClass.inlineClassField: IrField
    get() = fields.singleOrNull { it.isInlineClassField } ?: error("Not an inline class: ${render()}")

val IrFunction.isInlineClassFieldGetter: Boolean
    get() = (parent as? IrClass)?.valueClassKind is IrValueClassKind.Inline && this is IrSimpleFunction &&
            hasShape(dispatchReceiver = true) &&
            correspondingPropertySymbol?.let { it.owner.getter == this && it.owner.name == parentAsClass.inlineClassPropertyName } == true

val IrField.isInlineClassField: Boolean
    get() = (parent as? IrClass)?.valueClassKind is IrValueClassKind.Inline &&
            origin == IrDeclarationOrigin.PROPERTY_BACKING_FIELD &&
            correspondingPropertySymbol?.owner?.name == parentAsClass.inlineClassPropertyName &&
            !isStatic
