/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.declarations

import org.jetbrains.kotlin.descriptors.FullValueClassRepresentation
import org.jetbrains.kotlin.descriptors.InlineClassRepresentation
import org.jetbrains.kotlin.descriptors.ValueClassRepresentation
import org.jetbrains.kotlin.ir.types.IrSimpleType

sealed interface IrValueClassKind {
    /**
     * Not a value class.
     */
    data object NonValue : IrValueClassKind

    /**
     * An inline value class: `inline value class`, `@JvmInline value class`, or a legacy `inline class`.
     * A plain `value class` is an inline value class too when the `FullValueClasses` language feature is disabled.
     */
    class Inline(representation: Lazy<InlineClassRepresentation<IrSimpleType>?>) : IrValueClassKind {
        constructor(representation: InlineClassRepresentation<IrSimpleType>?) : this(lazyOf(representation))

        /**
         * The underlying property of the class.
         *
         * It is `null` for an `expect` class without a primary constructor, and for a class which is still being built:
         * the underlying type may refer to the type parameters of the class, so it can only be set after the class is created.
         */
        val representation: InlineClassRepresentation<IrSimpleType>? by representation

        override fun toString(): String = "Inline"
    }

    /**
     * A full value class: a `value class` which is not inline.
     *
     * Unless it is abstract or sealed, its underlying properties are the parameters of its primary constructor.
     */
    data object Full : IrValueClassKind
}

/**
 * Returns the same kind, with [transform] applied to the type of the underlying property of an inline class.
 */
fun IrValueClassKind.mapUnderlyingType(transform: (IrSimpleType) -> IrSimpleType): IrValueClassKind {
    val representation = (this as? IrValueClassKind.Inline)?.representation ?: return this
    return IrValueClassKind.Inline(
        InlineClassRepresentation(representation.underlyingPropertyName, transform(representation.underlyingType))
    )
}

internal fun IrValueClassKind.withRepresentation(representation: ValueClassRepresentation<IrSimpleType>?): IrValueClassKind =
    when (representation) {
        is InlineClassRepresentation -> IrValueClassKind.Inline(representation)
        is FullValueClassRepresentation -> IrValueClassKind.Full
        null -> if (this is IrValueClassKind.Inline) IrValueClassKind.Inline(null) else this
    }

internal fun IrValueClassKind.withIsValue(isValue: Boolean): IrValueClassKind =
    when {
        !isValue -> IrValueClassKind.NonValue
        this == IrValueClassKind.NonValue -> IrValueClassKind.Inline(null)
        else -> this
    }
