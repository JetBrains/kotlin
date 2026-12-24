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
import org.jetbrains.kotlin.ir.types.addAnnotations
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.irRichErrorType
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.types.model.TypeSubstitutorMarker
import org.jetbrains.kotlin.utils.memoryOptimizedMap

abstract class IrTypeRemapper : TypeSubstitutorMarker {
    abstract fun remapType(type: IrType): IrType

    object Empty : IrTypeRemapper() {
        override fun remapType(type: IrType): IrType {
            return type
        }
    }
}

/**
 * A base class with a bunch of useful utilities to write remappers.
 *
 * Handles logic of not recreating types if nothing changed within them, which is important for memory usage.
 *
 * Inheritors must define [remapTypeOrNull] and [remapTypeArgumentOrNull] functions, to define how remapping is performed.
 * By default [remapTypeArgumentOrNull] calls [remapTypeOrNull] and keeps projection kind. In both null means "nothing changed, keep as is".
 */
abstract class AbstractIrTypeRemapper() : IrTypeRemapper() {
    final override fun remapType(type: IrType): IrType {
        return remapTypeOrNull(type) ?: type
    }

    protected abstract fun remapTypeOrNull(type: IrType): IrType?

    protected open fun remapTypeArgumentOrNull(typeArgument: IrTypeArgument): IrTypeArgument? {
        return when (typeArgument) {
            is IrTypeProjection -> makeTypeProjection(this.remapTypeOrNull(typeArgument.type) ?: return null, typeArgument.variance)
            is IrStarProjection -> null
        }
    }

    protected fun remapRecursively(
        type: IrSimpleType,
        newClassifier: IrClassifierSymbol?,
        newAnnotations: List<IrAnnotation>?,
        fixedTypeArguments: List<IrTypeArgument>?,
    ): IrType? {
        val typeArguments = remapTypeArguments(fixedTypeArguments ?: type.arguments) ?: fixedTypeArguments
        val errorUnionElements = remapErrorUnionElements(type.errorUnionElements)
        return when {
            newAnnotations == null &&
                    typeArguments == null &&
                    newClassifier == null &&
                    errorUnionElements == null
                -> null

            type.errorUnionElements.isNotEmpty() -> {
                require(typeArguments.isNullOrEmpty())
                val errorUnionElements = errorUnionElements
                    ?.flatMapIndexedTo(LinkedHashSet()) { index, type ->
                        if (type.errorUnionElements.isEmpty()) {
                            sequenceOf(type)
                        } else if (index == 0) {
                            type.errorUnionElements.asSequence()
                        } else {
                            // When substituting for error variant, the primary type must be Nothing, skip it
                            type.errorUnionElements.asSequence().drop(1)
                        }
                    }?.toList()
                // Substitution can make all elements equal, e.g. `T | E` with `T := E`. Such a type is not a union.
                errorUnionElements?.singleOrNull()?.let { return it.addAnnotations(newAnnotations ?: type.annotations) }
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

    private fun remapTypeArguments(arguments: List<IrTypeArgument>): List<IrTypeArgument>? {
        var anyChanged = false
        val result = arguments.memoryOptimizedMap {
            val remappedArgument = remapTypeArgumentOrNull(it)
            if (remappedArgument != null) anyChanged = true
            remappedArgument ?: it
        }
        return if (anyChanged) result else null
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

/**
 * A base class for classifier -> classifier mappings.
 *
 * The behavior is defined by [remapClassifier], [remapAnnotations], [fixTypeArguments] methods.
 *
 * [remapClassifier] defines with which classifier the original one need to be remapped, null means don't touch
 * [remapAnnotations] defines how to process annotations, null means don't touch
 * [fixTypeArguments] can be used to replace type arguments before recursive remapping, null means don't do anything
 *
 * If all three would return null, and no change found by recursive remapping, the original type object will be returned from [remapType]
 */
abstract class BaseIrTypeRemapper() : AbstractIrTypeRemapper() {
    protected abstract fun remapClassifier(classifier: IrClassifierSymbol): IrClassifierSymbol?
    protected abstract fun remapAnnotations(annotations: List<IrAnnotation>): List<IrAnnotation>?
    protected open fun fixTypeArguments(classifier: IrClassifierSymbol, arguments: List<IrTypeArgument>): List<IrTypeArgument>? = null

    final override fun remapTypeOrNull(type: IrType): IrType? {
        if (type !is IrSimpleType) return null
        val newClassifier = remapClassifier(type.classifier)
        val newAnnotations = remapAnnotations(type.annotations)
        val fixedTypeArguments = fixTypeArguments(type.classifier, type.arguments)
        return remapRecursively(type, newClassifier, newAnnotations, fixedTypeArguments)
    }
}


class IrChainedRemapper(val first: IrTypeRemapper, val second: IrTypeRemapper) : IrTypeRemapper() {
    override fun remapType(type: IrType): IrType {
        val firstResult = first.remapType(type)
        return second.remapType(firstResult)
    }
}

fun IrTypeRemapper.chainedWith(other: IrTypeRemapper?): IrTypeRemapper {
    if (other == null) return this
    if (this === IrTypeRemapper.Empty) return other
    return IrChainedRemapper(this, other)
}
