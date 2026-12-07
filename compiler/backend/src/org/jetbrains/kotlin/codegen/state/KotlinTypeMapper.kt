/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.codegen.state

import org.jetbrains.kotlin.descriptors.ValueClassBackendAgnosticApi
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.inlineClassRepresentation
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.*
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.load.java.JvmAbi
import org.jetbrains.kotlin.load.kotlin.TypeMappingMode
import org.jetbrains.org.objectweb.asm.Type

abstract class KotlinTypeMapper {
    companion object {
        @JvmStatic
        fun mapUnderlyingTypeOfInlineClassType(irType: IrType, typeMapper: KotlinTypeMapperBase): Type {
            @OptIn(ValueClassBackendAgnosticApi::class)
            val underlyingType = irType.classOrNull?.owner?.let {
                getInlineClassUnderlyingType(it, treatCompatibleFullValueClassesAsInline = false)
            } ?: throw IllegalStateException("There should be underlying type for inline class type: $irType")
            return typeMapper.mapType(underlyingType, TypeMappingMode.DEFAULT)
        }

        const val BOX_JVM_METHOD_NAME = "box" + JvmAbi.IMPL_SUFFIX_FOR_INLINE_CLASS_MEMBERS

        const val UNBOX_JVM_METHOD_NAME = "unbox" + JvmAbi.IMPL_SUFFIX_FOR_INLINE_CLASS_MEMBERS
    }
}

/**
 * Replace inline classes by their underlying types.
 */
fun IrType.unboxInlineClass() = unboxInlineClassOrNull(substituteTypeArguments = false) ?: this

/**
 * Unwraps inline class types to their underlying representation.
 * Returns null if the type cannot be unboxed.
 *
 * With [substituteTypeArguments], an underlying type parameter of a non-null inline class type gets the nullability
 * of the type argument substituted for it, e.g. `T?` for `Generic<String?>` and `T & Any` for `Generic<String>`.
 * The JVM representation of the result does not depend on it.
 */
fun IrType.unboxInlineClassOrNull(substituteTypeArguments: Boolean): IrType? {
    val klass = classOrNull?.owner ?: return null
    val representation = klass.inlineClassRepresentation ?: return null

    // TODO: Apply type substitutions
    var underlyingType = representation.underlyingType.unboxInlineClass()
    if (!underlyingType.isNullable() && underlyingType.isTypeParameter()) {
        underlyingType = underlyingType.erasedUpperBound.defaultType
    }
    if (!isNullable()) {
        return if (substituteTypeArguments) underlyingType.withNullabilityOfSubstitutedUnderlyingType(this, klass)
        else underlyingType
    }
    if (underlyingType.isNullable() || underlyingType.isPrimitiveType())
        return null
    return underlyingType.makeNullable()
}

private fun IrType.withNullabilityOfSubstitutedUnderlyingType(type: IrType, klass: IrClass): IrType {
    if (!isTypeParameter() || type !is IrSimpleType) return this
    val typeArguments = type.arguments.mapIndexed { index, argument ->
        argument.typeOrNull ?: klass.typeParameters[index].defaultType
    }
    val substitutedType = klass.inlineClassRepresentation!!.underlyingType.substitute(klass.typeParameters, typeArguments)
    val unboxedSubstitutedType = substitutedType.unboxInlineClassOrNull(substituteTypeArguments = true) ?: substitutedType
    return when {
        !unboxedSubstitutedType.isNullable() -> makeNotNull()
        unboxedSubstitutedType.isTypeParameter() && !unboxedSubstitutedType.isMarkedNullable() -> this
        else -> makeNullable()
    }
}

@OptIn(ValueClassBackendAgnosticApi::class)
private val IrClass.inlineClassRepresentation
    get() = inlineClassRepresentation(treatCompatibleFullValueClassesAsInline = false)
