/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.mapping

import org.jetbrains.kotlin.backend.jvm.JvmLoweredDeclarationOrigin
import org.jetbrains.kotlin.backend.jvm.errorUnionManglingApplied
import org.jetbrains.kotlin.backend.jvm.ir.suspendFunctionOriginal
import org.jetbrains.kotlin.codegen.state.md5base64
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.util.erasedUpperBound
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable

/**
 * A function is mangled if its signature references union types in any way.
 *
 * The actual hash depends on each parameter type / return type:
 * - If it does not reference union types in any way, only its presence participates in hash computation.
 * - The erased upper bound is considered. If type is a union type, the upper bound of the primary type is used.
 */
fun errorUnionHash(function: IrSimpleFunction): String? {
    if (function.errorUnionManglingApplied) {
        return null
    }

    // Use suspend function original, because the view has `Any` return type
    val returnType = function.suspendFunctionOriginal().returnType

    if (function.typeParameters.none { typeParameter -> typeParameter.superTypes.any { it.referencesErrorUnions() } } &&
        function.parameters.none { it.type.referencesErrorUnions() } &&
        !returnType.referencesErrorUnions()
    ) {
        return null
    }

    fun StringBuilder.appendType(type: IrType) {
        if (type !is IrSimpleType || !type.referencesErrorUnions()) {
            append('_')
            return
        }
        val primaryType = type.errorUnionElements.firstOrNull() ?: type
        append('L')
        append(primaryType.erasedUpperBound.fqNameWhenAvailable!!)
        append(';')
    }

    return md5base64(buildString {
        for (parameter in function.parameters) {
            if (parameter.origin != JvmLoweredDeclarationOrigin.CONTINUATION_CLASS) {
                appendType(parameter.type)
            }
        }
        append(':')
        appendType(returnType)
    })
}

private fun IrType.referencesErrorUnions(visited: MutableSet<IrSimpleType> = mutableSetOf()): Boolean {
    if (this !is IrSimpleType) return false
    if (!visited.add(this)) return false
    if (errorUnionElements.isNotEmpty()) return true
    if (arguments.any { it is IrTypeProjection && it.type.referencesErrorUnions(visited) }) return true
    return (classifier as? IrTypeParameterSymbol)?.owner?.superTypes?.any { it.referencesErrorUnions(visited) } == true
}
