/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.util

import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrStarProjection
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeArgument
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.irRichErrorType
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.types.model.TypeSubstitutorMarker
import org.jetbrains.kotlin.utils.memoryOptimizedMap

interface TypeRemapper : TypeSubstitutorMarker {
    fun remapType(type: IrType): IrType

    object Empty : TypeRemapper {
        override fun remapType(type: IrType): IrType {
            return type
        }
    }
}

abstract class AbstractTypeRemapper() : TypeRemapper {
    // In all functions below, `null` means that the value has not changed after remapping and can be reused at the call site.
    protected abstract fun remapTypeOrNull(type: IrType): IrType?

    // by default remap inner type and keep projection kind
    protected open fun remapTypeArgumentOrNull(typeArgument: IrTypeArgument): IrTypeArgument? {
        return when (typeArgument) {
            is IrTypeProjection -> makeTypeProjection(this.remapTypeOrNull(typeArgument.type) ?: return null, typeArgument.variance)
            is IrStarProjection -> null
        }
    }

    protected fun remapTypeArguments(arguments: List<IrTypeArgument>): List<IrTypeArgument>? {
        var anyChanged = false
        val result = arguments.memoryOptimizedMap {
            val remappedArgument = remapTypeArgumentOrNull(it)
            if (remappedArgument != null) anyChanged = true
            remappedArgument ?: it
        }
        return if (anyChanged) result else null
    }

    final override fun remapType(type: IrType): IrType {
        return remapTypeOrNull(type) ?: type
    }

}

abstract class BaseTypeRemapper() : AbstractTypeRemapper() {
    protected abstract fun remapClassifier(classifier: IrClassifierSymbol): IrClassifierSymbol?
    protected abstract fun remapAnnotations(annotations: List<IrAnnotation>): List<IrAnnotation>?
    protected open fun fixTypeArguments(classifier: IrClassifierSymbol, arguments: List<IrTypeArgument>): List<IrTypeArgument>? = null

    final override fun remapTypeOrNull(type: IrType): IrType? {
        if (type !is IrSimpleType) return null
        val newClassifier = remapClassifier(type.classifier)
        val fixedTypeArguments = fixTypeArguments(type.classifier, type.arguments)
        val typeArguments = remapTypeArguments(fixedTypeArguments ?: type.arguments) ?: fixedTypeArguments
        val errorUnionElements = remapErrorUnionElements(type.errorUnionElements)
        val newAnnotations = remapAnnotations(type.annotations)
        return when {
            newAnnotations == null &&
                    typeArguments == null &&
                    newClassifier == null &&
                    errorUnionElements == null
                -> null

            type.errorUnionElements.isNotEmpty() -> {
                require(typeArguments.isNullOrEmpty())
                irRichErrorType(
                    anyClassifier = newClassifier ?: type.classifier,
                    errorUnionElements = errorUnionElements ?: type.errorUnionElements,
                    annotations = newAnnotations ?: type.annotations,
                )
            }

            else -> IrSimpleTypeImpl(
                newClassifier ?: type.classifier,
                type.nullability,
                typeArguments ?: type.arguments,
                newAnnotations ?: type.annotations,
            )
        }
    }

    private fun remapErrorUnionElements(elements: List<IrSimpleType>): List<IrSimpleType>? {
        if (elements.isEmpty()) return null
        var anyChanged = false
        val result = elements.memoryOptimizedMap {
            val remappedArgument = remapTypeOrNull(it)
            if (remappedArgument != null) anyChanged = true
            remappedArgument as IrSimpleType? ?: it
        }
        return if (anyChanged) result else null
    }
}


class IrChainedRemapper(val first: TypeRemapper, val second: TypeRemapper) : TypeRemapper {
    override fun remapType(type: IrType): IrType {
        val firstResult = first.remapType(type)
        return second.remapType(firstResult)
    }
}

fun TypeRemapper.chainedWith(other: TypeRemapper?): TypeRemapper {
    if (other == null) return this
    if (this === TypeRemapper.Empty) return other
    return IrChainedRemapper(this, other)
}
