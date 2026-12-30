/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.declarations

import org.jetbrains.kotlin.descriptors.InlineClassRepresentation
import org.jetbrains.kotlin.ir.types.IrSimpleType

/**
 * Tells whether a class is a Kotlin value class, and whether it is inline or full.
 * See [org.jetbrains.kotlin.descriptors.ValueClassRepresentation] for the difference between inline and full value classes.
 *
 * A Java value class has the kind [NonValue]. Use [org.jetbrains.kotlin.ir.isJavaValueClass] to recognize it.
 *
 * An inline value class has the kind [Inline] or [ExpectInline]. Most code runs after `expect` classes are removed,
 * so there it is enough to check for [Inline].
 *
 * Don't compare the kinds of two classes with `==`: [Inline] is compared by identity, not by its representation.
 */
sealed interface IrValueClassKind {
    data object NonValue : IrValueClassKind

    /**
     * The [representation] is lazy, because the underlying type may refer to the type parameters of the class.
     */
    class Inline(representation: Lazy<InlineClassRepresentation<IrSimpleType>>) : IrValueClassKind {
        constructor(representation: InlineClassRepresentation<IrSimpleType>) : this(lazyOf(representation))

        val representation: InlineClassRepresentation<IrSimpleType> by representation

        override fun toString(): String = "Inline"
    }

    /**
     * An `expect` inline value class without a primary constructor.
     */
    data object ExpectInline : IrValueClassKind

    /**
     * The underlying properties are the parameters of the primary constructor. Abstract and sealed classes have no underlying
     * properties.
     *
     * The primary constructor may be missing in an `expect` class. It may also be missing in a class from a dependency if it is
     * private, because private constructors of such classes are not always loaded.
     */
    data object Full : IrValueClassKind
}

fun IrValueClassKind.mapUnderlyingType(transform: (IrSimpleType) -> IrSimpleType): IrValueClassKind {
    val representation = (this as? IrValueClassKind.Inline)?.representation ?: return this
    return IrValueClassKind.Inline(
        InlineClassRepresentation(representation.underlyingPropertyName, transform(representation.underlyingType))
    )
}
