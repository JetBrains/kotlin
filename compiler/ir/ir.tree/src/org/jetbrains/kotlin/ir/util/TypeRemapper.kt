/*
 * Copyright 2010-2018 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.util

import org.jetbrains.kotlin.ir.types.AbstractIrTypeSubstitutor
import org.jetbrains.kotlin.ir.types.IrStarProjection
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeArgument
import org.jetbrains.kotlin.ir.types.IrTypeProjection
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
