/*
 * Copyright 2010-2019 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.builders.declarations

import org.jetbrains.kotlin.CompilerVersionOfApiDeprecation
import org.jetbrains.kotlin.DeprecatedCompilerApi
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.InlineClassRepresentation
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrValueClassKind
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.util.remapTypeParameters

class IrClassBuilder : IrDeclarationBuilder() {
    var kind: ClassKind = ClassKind.CLASS
    var modality: Modality = Modality.FINAL

    var isCompanion: Boolean = false
    var isInner: Boolean = false
    var isData: Boolean = false
    var isExternal: Boolean = false
    var valueClassKind: IrValueClassKind = IrValueClassKind.NonValue
    var isExpect: Boolean = false
    var isFun: Boolean = false
    var hasEnumEntries: Boolean = false

    @DeprecatedCompilerApi(
        CompilerVersionOfApiDeprecation._2_5_20,
        message = "Use `valueClassKind` instead. " +
                "To build a value class, set it to `IrValueClassKind.Inline(...)` or `IrValueClassKind.Full`",
        replaceWith = "valueClassKind != IrValueClassKind.NonValue",
    )
    val isValue: Boolean
        get() = valueClassKind != IrValueClassKind.NonValue

    private var genericInlineClassToCopy: IrClass? = null

    /**
     * If [from] is a generic inline class, the underlying type of the new class is computed when it is first read. The type parameters
     * must be copied before that, for example with `newClass.copyTypeParametersFrom(from)`.
     */
    fun updateFrom(from: IrClass) {
        super.updateFrom(from)

        kind = from.kind
        modality = from.modality
        isCompanion = from.isCompanion
        isInner = from.isInner
        isData = from.isData
        isExternal = from.isExternal
        valueClassKind = from.valueClassKind
        genericInlineClassToCopy = from.takeIf { it.valueClassKind is IrValueClassKind.Inline && it.typeParameters.isNotEmpty() }
        isExpect = from.isExpect
        isFun = from.isFun
        hasEnumEntries = from.hasEnumEntries
    }

    internal fun computeValueClassKind(newClass: IrClass): IrValueClassKind {
        val kind = valueClassKind
        val source = genericInlineClassToCopy
        // The kind may have been replaced after `updateFrom`.
        if (kind !is IrValueClassKind.Inline || source == null || kind !== source.valueClassKind) return kind
        return IrValueClassKind.Inline(lazy {
            check(newClass.typeParameters.size == source.typeParameters.size) {
                "Copy the type parameters of ${source.name} to ${newClass.name} before reading its representation, or set `valueClassKind`"
            }
            val representation = kind.representation
            InlineClassRepresentation(
                representation.underlyingPropertyName,
                representation.underlyingType.remapTypeParameters(source, newClass) as IrSimpleType,
            )
        })
    }
}
