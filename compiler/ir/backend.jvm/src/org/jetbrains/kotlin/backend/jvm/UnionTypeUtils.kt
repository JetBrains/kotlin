/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.kotlin.backend.jvm.ir.getJvmNameFromAnnotation
import org.jetbrains.kotlin.backend.jvm.ir.suspendFunctionOriginal
import org.jetbrains.kotlin.backend.jvm.mapping.IrTypeMapper
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.load.kotlin.TypeMappingMode

fun IrFunction.computeUnionTypeSignatureForMangling(typeMapper: IrTypeMapper, mangleReturnType: Boolean): String? {
    val parameters = nonDispatchParameters
    val returnType = suspendFunctionOriginal().returnType.takeIf { mangleReturnType && it.isUnion }

    if (parameters.none { it.type.isUnion } && returnType == null) return null

    fun StringBuilder.appendType(type: IrType) {
        val primaryType = (type as? IrSimpleType)?.errorUnionElements?.firstOrNull()
        if (primaryType != null) {
            append(typeMapper.mapType(primaryType, mode = TypeMappingMode.DEFAULT, materialized = false).descriptor)
        } else {
            append('_')
        }
    }

    return buildString {
        parameters.forEach { appendType(it.type) }
        returnType?.let {
            append(':')
            appendType(it)
        }
    }
}

fun IrFunction.unionTypeShouldBeHiddenButNotMangled() =
    !(DescriptorVisibilities.isPrivate(visibility) || isLocal || origin.isSynthetic) && // No reason to hide
            getJvmNameFromAnnotation() == null && // JvmName disables mangling
            !dontHideBecauseMangled &&
            referencesUnionTypes()

private inline val IrFunction.dontHideBecauseMangled
    get() = hasMangledReturnType || (hasMangledParameters() && !isInlineClassFieldGetter)

fun IrFunction.referencesUnionTypes(): Boolean {
    return allTypeParameters.any { typeParameter -> typeParameter.superTypes.any { it.referencesUnionTypes() } } ||
            nonDispatchParameters.any { it.type.referencesUnionTypes() } ||
            suspendFunctionOriginal().returnType.referencesUnionTypes()
}

fun IrType.referencesUnionTypes(visited: MutableSet<IrType> = mutableSetOf()): Boolean {
    if (this !is IrSimpleType) return false
    if (!visited.add(this)) return false
    if (isUnion) return true
    if (arguments.any { it is IrTypeProjection && it.type.referencesUnionTypes(visited) }) return true
    return (classifier as? IrTypeParameterSymbol)?.owner?.superTypes?.any { it.referencesUnionTypes(visited) } == true
}
