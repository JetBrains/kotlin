/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// This file was generated automatically. See compiler/ir/ir.tree/tree-generator/ReadMe.md.
// DO NOT MODIFY IT MANUALLY.

package org.jetbrains.kotlin.ir.declarations

import org.jetbrains.kotlin.CompilerVersionOfApiDeprecation
import org.jetbrains.kotlin.DeprecatedCompilerApi
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.SourceElement
import org.jetbrains.kotlin.descriptors.ValueClassRepresentation
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.util.transformIfNeeded
import org.jetbrains.kotlin.ir.util.transformInPlace
import org.jetbrains.kotlin.ir.visitors.IrTransformer
import org.jetbrains.kotlin.ir.visitors.IrVisitor

/**
 * Generated from: [org.jetbrains.kotlin.ir.generator.IrTree.class]
 */
abstract class IrClass : IrDeclarationBase(), IrPossiblyExternalDeclaration, IrDeclarationWithVisibility, IrTypeParametersContainer, IrDeclarationContainer, IrMetadataSourceOwner {
    abstract override val symbol: IrClassSymbol

    abstract var kind: ClassKind

    abstract var modality: Modality

    abstract var isCompanion: Boolean

    abstract var isInner: Boolean

    abstract var isData: Boolean

    /**
     * Tells whether this class is a regular class, an inline value class, or a full value class.
     *
     * The kind of an inline class also stores its underlying property, see [IrValueClassKind.Inline.representation].
     * Only an `expect` inline class may have none.
     */
    abstract var valueClassKind: IrValueClassKind

    abstract var isExpect: Boolean

    abstract var isFun: Boolean

    abstract var isError: Boolean

    /**
     * Returns true iff this is a class loaded from dependencies which has the `HAS_ENUM_ENTRIES` metadata flag set.
     * This flag is useful for Kotlin/JVM to determine whether an enum class from dependency actually has the `entries` property
     * in its bytecode, as opposed to whether it has it in its member scope, which is true even for enum classes compiled by
     * old versions of Kotlin which did not support the EnumEntries language feature.
     */
    abstract var hasEnumEntries: Boolean

    abstract val source: SourceElement

    abstract var superTypes: List<IrType>

    abstract var thisReceiver: IrValueParameter?

    /**
     * If this is a sealed class or interface, this list contains symbols of all its immediate subclasses.
     * Otherwise, this is an empty list.
     *
     * NOTE: If this [IrClass] was deserialized from a klib, this list will always be empty!
     * See [KT-54028](https://youtrack.jetbrains.com/issue/KT-54028).
     */
    abstract var sealedSubclasses: List<IrClassSymbol>

    @DeprecatedCompilerApi(
        CompilerVersionOfApiDeprecation._2_5_20,
        message = "Use `valueClassKind` instead: setting `isValue` to `true` corresponds to " +
                "`IrValueClassKind.Inline` for a regular class",
        replaceWith = "valueClassKind != IrValueClassKind.NonValue",
    )
    var isValue: Boolean
        get() = valueClassKind != IrValueClassKind.NonValue
        set(value) {
            valueClassKind = valueClassKind.withIsValue(value)
        }

    /**
     * The underlying property of this class if it is an inline class, see [ValueClassRepresentation].
     *
     * It is `null` for a full value class: its underlying properties are the parameters of its primary constructor.
     *
     * Setting a non-null representation also sets the matching [valueClassKind].
     */
    @DeprecatedCompilerApi(
        CompilerVersionOfApiDeprecation._2_5_20,
        message = "Use `valueClassKind` instead: it stores the underlying property of an inline class. " +
                "The underlying properties of a full value class are the parameters of its primary constructor",
        replaceWith = "inlineClassRepresentation",
    )
    var valueClassRepresentation: ValueClassRepresentation<IrSimpleType>?
        get() = inlineClassRepresentation
        set(value) {
            valueClassKind = valueClassKind.withRepresentation(value)
        }

    override fun <R, D> accept(visitor: IrVisitor<R, D>, data: D): R =
        visitor.visitClass(this, data)

    override fun <D> acceptChildren(visitor: IrVisitor<Unit, D>, data: D) {
        typeParameters.forEach { it.accept(visitor, data) }
        declarations.forEach { it.accept(visitor, data) }
        thisReceiver?.accept(visitor, data)
    }

    override fun <D> transformChildren(transformer: IrTransformer<D>, data: D) {
        typeParameters = typeParameters.transformIfNeeded(transformer, data)
        declarations.transformInPlace(transformer, data)
        thisReceiver = thisReceiver?.transform(transformer, data)
    }
}
