/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.overrides

import org.jetbrains.kotlin.ir.declarations.*
import org.jetbrains.kotlin.ir.expressions.IrAnnotation
import org.jetbrains.kotlin.ir.symbols.IrClassifierSymbol
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.symbols.impl.IrTypeParameterSymbolImpl
import org.jetbrains.kotlin.ir.types.*
import org.jetbrains.kotlin.ir.util.SimpleTypeRemapper
import org.jetbrains.kotlin.ir.util.SymbolRemapper
import org.jetbrains.kotlin.ir.util.chainedWith
import org.jetbrains.kotlin.ir.util.findAnnotation
import org.jetbrains.kotlin.name.StandardClassIds.Annotations.EnhancedNullability
import org.jetbrains.kotlin.name.StandardClassIds.Annotations.FlexibleNullability
import org.jetbrains.kotlin.utils.addIfNotNull

class CopyIrTreeWithSymbolsForFakeOverrides(
    private val overridableMember: IrOverridableMember,
    private val substitution: Map<IrTypeParameterSymbol, IrType>,
    private val parentClass: IrClass,
) {
    fun copy(): IrOverridableMember {
        val typeParameters: Map<IrTypeParameterSymbol, IrTypeParameterSymbol> = when (overridableMember) {
            is IrFunction -> overridableMember.typeParameters
            is IrProperty -> (overridableMember.getter?.typeParameters.orEmpty() + overridableMember.setter?.typeParameters.orEmpty())
        }.associate {
            it.symbol to IrTypeParameterSymbolImpl()
        }

        // The new type parameter symbols are not bound yet, so `IrTypeParameterRemapper` is not applicable here.
        val memberTypeParametersRemapper = SimpleTypeRemapper(
            object : SymbolRemapper.Empty() {
                override fun getReferencedTypeParameter(symbol: IrTypeParameterSymbol): IrClassifierSymbol =
                    typeParameters[symbol] ?: symbol
            }
        )
        val superClassParametersSubstitutor = FakeOverrideTypeSubstitutor(substitution)
        val copier = FakeOverrideCopier(
            typeParameters,
            memberTypeParametersRemapper.chainedWith(superClassParametersSubstitutor),
            parentClass,
        )

        return when (overridableMember) {
            is IrSimpleFunction -> copier.copySimpleFunction(overridableMember)
            is IrProperty -> copier.copyProperty(overridableMember)
        }
    }

    private class FakeOverrideTypeSubstitutor(
        val substitution: Map<IrTypeParameterSymbol, IrType>
    ) : BaseIrTypeSubstitutor() {
        override fun getSubstitutionArgument(typeParameter: IrTypeParameterSymbol): IrTypeArgument? {
            // An error type comes from a missing dependency. Lowerings do not expect it in signatures, so keep the type parameter.
            return substitution[typeParameter]?.takeIf { it !is IrErrorType }
        }

        override fun isEmptySubstitution(): Boolean {
            return substitution.isEmpty()
        }

        override fun IrType.mergeAnnotations(annotations: List<IrAnnotation>): IrType {
            // Flexible types are represented as a type annotation in IR, so we need to keep it when substituting type during override.
            // Note that it's incorrect to merge _all_ type annotations though, because for a Collection subclass:
            //
            //     abstract class Z : Collection<Int>
            //
            // `Z.contains` should have the signature `(Int) -> Boolean`, NOT `(@UnsafeVariance Int) -> Boolean` which would occur if we
            // copied all type annotations.
            return addAnnotations(buildList {
                for (fqName in TYPE_ANNOTATIONS_TO_MERGE) {
                    addIfNotNull(annotations.findAnnotation(fqName))
                }
            })
        }
    }

    private companion object {
        // TODO (KT-64715): RawTypeAnnotation, FlexibleMutability, RawType, FlexibleArrayElementVariance?
        val TYPE_ANNOTATIONS_TO_MERGE = listOf(
            FlexibleNullability.asSingleFqName(),
            EnhancedNullability.asSingleFqName(),
        )
    }
}
