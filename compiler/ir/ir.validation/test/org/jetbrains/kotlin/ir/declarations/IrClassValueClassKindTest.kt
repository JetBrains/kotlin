/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.declarations

import org.jetbrains.kotlin.descriptors.InlineClassRepresentation
import org.jetbrains.kotlin.ir.TestIrBuiltins
import org.jetbrains.kotlin.ir.builders.declarations.IrClassBuilder
import org.jetbrains.kotlin.ir.builders.declarations.addTypeParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildClass
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.defaultType
import org.jetbrains.kotlin.ir.util.copyTypeParametersFrom
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.name.Name
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class IrClassValueClassKindTest {
    private val inlineRepresentation =
        InlineClassRepresentation(Name.identifier("value"), TestIrBuiltins.intType as IrSimpleType)

    private val kindWithRepresentation = IrValueClassKind.Inline(inlineRepresentation)

    private val allKinds = listOf(IrValueClassKind.NonValue, kindWithRepresentation, IrValueClassKind.ExpectInline, IrValueClassKind.Full)

    private val IrValueClassKind.inlineRepresentation: InlineClassRepresentation<IrSimpleType>?
        get() = (this as? IrValueClassKind.Inline)?.representation

    private fun buildClass(kind: IrValueClassKind = IrValueClassKind.NonValue): IrClass =
        IrFactoryImpl.buildClass {
            name = Name.identifier("Test")
            valueClassKind = kind
        }

    @Test
    fun `mapUnderlyingType keeps kind and changes type`() {
        val stringType = TestIrBuiltins.stringType as IrSimpleType
        for (kind in allKinds - kindWithRepresentation) {
            assertSame(kind, kind.mapUnderlyingType { stringType })
        }
        val mapped = kindWithRepresentation.mapUnderlyingType { stringType }.inlineRepresentation
        assertEquals(Name.identifier("value"), mapped?.underlyingPropertyName)
        assertEquals(stringType, mapped?.underlyingType)
    }

    @Test
    fun `updateFrom of class builder copies kind`() {
        for (kind in allKinds) {
            val builder = IrClassBuilder().apply { updateFrom(buildClass(kind)) }
            assertSame(kind, builder.valueClassKind)
        }
    }

    @Test
    fun `updateFrom of class builder remaps underlying type of generic inline class`() {
        val generic = buildClass()
        val typeParameter = generic.addTypeParameter("T", TestIrBuiltins.anyType)
        generic.valueClassKind =
            IrValueClassKind.Inline(InlineClassRepresentation(Name.identifier("value"), typeParameter.defaultType))

        val copy = IrFactoryImpl.buildClass {
            updateFrom(generic)
            name = Name.identifier("Copy")
        }
        assertTrue(copy.valueClassKind is IrValueClassKind.Inline)
        val exception = assertThrows<IllegalStateException> { copy.inlineClassRepresentation }
        assertTrue("Copy the type parameters" in exception.message.orEmpty(), exception.message)

        copy.copyTypeParametersFrom(generic)
        assertEquals(copy.typeParameters.single().symbol, copy.inlineClassRepresentation?.underlyingType?.classifier)
    }

    @Test
    fun `deep copy keeps kind and representation`() {
        for (kind in allKinds) {
            val copy = buildClass(kind).deepCopyWithSymbols()
            assertEquals(kind::class, copy.valueClassKind::class)
            assertEquals(
                kind.inlineRepresentation?.underlyingPropertyNamesToTypes,
                copy.inlineClassRepresentation?.underlyingPropertyNamesToTypes,
            )
        }
    }
}
