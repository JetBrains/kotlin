/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

// This file was generated automatically. See compiler/ir/ir.tree/tree-generator/ReadMe.md.
// DO NOT MODIFY IT MANUALLY.

@file:Suppress("DuplicatedCode")

package org.jetbrains.kotlin.ir.declarations.impl

import org.jetbrains.kotlin.descriptors.*
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrImplementationDetail
import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.name.Name

class IrClassImpl @IrImplementationDetail constructor(
    override var startOffset: Int,
    override var endOffset: Int,
    override var origin: IrDeclarationOrigin,
    override val factory: IrFactory,
    override var name: Name,
    override var visibility: DescriptorVisibility,
    override val symbol: IrClassSymbol,
    override var kind: ClassKind,
    override var modality: Modality,
    override val source: SourceElement,
) : IrClass() {
    override var attributeOwnerId: IrElement = this

    override var annotations: List<IrAnnotation> = emptyList()

    override var isExternal: Boolean = false

    override var typeParameters: List<IrTypeParameter> = emptyList()

    @UnsafeDuringIrConstructionAPI
    override val declarations: MutableList<IrDeclaration> = ArrayList()

    override var metadata: MetadataSource? = null

    override var isCompanion: Boolean = false

    override var isInner: Boolean = false

    override var isData: Boolean = false

    override var valueClassKind: IrValueClassKind = IrValueClassKind.NON_VALUE
        set(value) {
            field = value
            val representationMatches = when (value) {
                IrValueClassKind.NON_VALUE -> valueClassRepresentation == null
                IrValueClassKind.INLINE -> valueClassRepresentation is InlineClassRepresentation
                IrValueClassKind.FULL -> valueClassRepresentation is FullValueClassRepresentation
            }
            if (!representationMatches) {
                valueClassRepresentation = null
            }
        }

    override var isExpect: Boolean = false

    override var isFun: Boolean = false

    override var isError: Boolean = false

    override var hasEnumEntries: Boolean = false

    override var superTypes: List<IrType> = emptyList()

    override var thisReceiver: IrValueParameter? = null
        set(value) {
            field = value
            value?.kind = IrParameterKind.DispatchReceiver
        }

    override var valueClassRepresentation: ValueClassRepresentation<IrSimpleType>? = null
        set(value) {
            field = value
            when (value) {
                is InlineClassRepresentation -> valueClassKind = IrValueClassKind.INLINE
                is FullValueClassRepresentation -> valueClassKind = IrValueClassKind.FULL
                null -> {}
            }
        }

    override var sealedSubclasses: List<IrClassSymbol> = emptyList()

    init {
        symbol.bind(this)
    }
}
