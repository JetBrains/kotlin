/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.backend.jvm.ir.getJvmNameFromAnnotation
import org.jetbrains.kotlin.backend.jvm.ir.suspendFunctionOriginal
import org.jetbrains.kotlin.backend.jvm.mapping.IrTypeMapper
import org.jetbrains.kotlin.codegen.state.md5base64
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*

fun IrFunction.computeUnionTypeMangleSuffix(typeMapper: IrTypeMapper, mangleReturnType: Boolean): String? {
    val parameters = nonDispatchParameters
    val returnType = suspendFunctionOriginal().returnType.takeIf { mangleReturnType && it.isUnion }

    if (parameters.none { it.type.isUnion } && returnType == null) return null

    fun StringBuilder.appendType(type: IrType) {
        val primaryType = (type as? IrSimpleType)?.errorUnionElements?.firstOrNull()
        if (primaryType != null) {
            append(typeMapper.boxType(primaryType).descriptor)
        } else {
            append('_')
        }
    }

    return md5base64(buildString {
        parameters.forEach { appendType(it.type) }
        returnType?.let {
            append(':')
            appendType(it)
        }
    })
}

fun IrFunction.unionTypeShouldBeHiddenButNotMangled() =
    !DescriptorVisibilities.isPrivate(visibility) && // No reason to hide private
            getJvmNameFromAnnotation() == null && // JvmName disables mangling
            !(hasMangledParameters() || hasMangledReturnType) && // Mangled during inline replacement
            referencesUnionTypes()

fun IrFunction.referencesUnionTypes(): Boolean {
    return allTypeParameters.any { typeParameter -> typeParameter.superTypes.any { it.referencesUnionTypes() } } ||
            nonDispatchParameters.any { it.type.referencesUnionTypes() } ||
            suspendFunctionOriginal().returnType.referencesUnionTypes()
}

fun IrType.referencesUnionTypes(visited: MutableSet<IrType> = mutableSetOf()): Boolean {
    if (this !is IrSimpleType) return false
    if (!visited.add(this)) return false
    if (errorUnionElements.isNotEmpty()) return true
    if (arguments.any { it is IrTypeProjection && it.type.referencesUnionTypes(visited) }) return true
    return (classifier as? IrTypeParameterSymbol)?.owner?.superTypes?.any { it.referencesUnionTypes(visited) } == true
}
