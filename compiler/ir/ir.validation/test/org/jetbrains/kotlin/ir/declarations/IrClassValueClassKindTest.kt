/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.declarations

import org.jetbrains.kotlin.DeprecatedCompilerApi
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.InlineClassRepresentation
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.SourceElement
import org.jetbrains.kotlin.descriptors.SourceFile
import org.jetbrains.kotlin.ir.TestIrBuiltins
import org.jetbrains.kotlin.ir.builders.declarations.IrClassBuilder
import org.jetbrains.kotlin.ir.builders.declarations.buildClass
import org.jetbrains.kotlin.ir.builders.declarations.isValue
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.ir.symbols.impl.IrClassSymbolImpl
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.name.Name
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

@OptIn(DeprecatedCompilerApi::class)
class IrClassValueClassKindTest {
    private val inlineRepresentation =
        InlineClassRepresentation(Name.identifier("value"), TestIrBuiltins.intType as IrSimpleType)

    private val kindWithRepresentation = IrValueClassKind.Inline(inlineRepresentation)

    private val allKinds = listOf(IrValueClassKind.NonValue, IrValueClassKind.Inline(null), kindWithRepresentation, IrValueClassKind.Full)

    private val IrValueClassKind.inlineRepresentation: InlineClassRepresentation<IrSimpleType>?
        get() = (this as? IrValueClassKind.Inline)?.representation

    private fun assertSameKind(expected: IrValueClassKind, actual: IrValueClassKind) {
        assertEquals(expected::class, actual::class)
        assertSame(expected.inlineRepresentation, actual.inlineRepresentation)
    }

    private val classFlags: List<Pair<String, IrClass.() -> Boolean>> = listOf(
        "isExternal" to { isExternal },
        "isCompanion" to { isCompanion },
        "isInner" to { isInner },
        "isData" to { isData },
        "isExpect" to { isExpect },
        "isFun" to { isFun },
        "isError" to { isError },
        "hasEnumEntries" to { hasEnumEntries },
    )

    private val source = SourceElement { SourceFile.NO_SOURCE_FILE }

    private fun buildClass(kind: IrValueClassKind = IrValueClassKind.NonValue): IrClass =
        IrFactoryImpl.buildClass {
            name = Name.identifier("Test")
            valueClassKind = kind
        }

    private fun createClass(isValue: Boolean, flags: Set<String> = emptySet()): IrClass =
        IrFactoryImpl.createClass(
            startOffset = 1,
            endOffset = 2,
            origin = IrDeclarationOrigin.DEFINED,
            name = Name.identifier("Test"),
            visibility = DescriptorVisibilities.PUBLIC,
            symbol = IrClassSymbolImpl(),
            kind = ClassKind.CLASS,
            modality = Modality.FINAL,
            isExternal = "isExternal" in flags,
            isCompanion = "isCompanion" in flags,
            isInner = "isInner" in flags,
            isData = "isData" in flags,
            isValue = isValue,
            isExpect = "isExpect" in flags,
            isFun = "isFun" in flags,
            isError = "isError" in flags,
            hasEnumEntries = "hasEnumEntries" in flags,
            source = source,
        )

    @Test
    fun `class is regular by default`() {
        val klass = buildClass()
        assertEquals(IrValueClassKind.NonValue, klass.valueClassKind)
        assertNull(klass.valueClassRepresentation)
        assertNull(klass.inlineClassRepresentation)
        assertEquals(false, klass.isValue)
    }

    @Test
    fun `representation of inline class is taken from kind`() {
        for (kind in allKinds) {
            val klass = buildClass().apply { valueClassKind = kind }
            assertSame(kind, klass.valueClassKind)
            assertSame(kind.inlineRepresentation, klass.inlineClassRepresentation)
            assertSame(kind.inlineRepresentation, klass.valueClassRepresentation)
        }
    }

    @Test
    fun `lazy representation is computed on first access`() {
        var computed = 0
        val kind = IrValueClassKind.Inline(lazy { computed++; inlineRepresentation })
        val klass = buildClass(kind)
        assertEquals(true, klass.isValue)
        assertEquals(true, klass.isInlineClass)
        assertEquals(0, computed)
        assertSame(inlineRepresentation, klass.inlineClassRepresentation)
        assertSame(inlineRepresentation, klass.inlineClassRepresentation)
        assertEquals(1, computed)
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
    fun `isValue is true for value class of any kind`() {
        for (kind in allKinds) {
            assertEquals(kind != IrValueClassKind.NonValue, buildClass(kind).isValue)
        }
    }

    @Test
    fun `isValue of class builder`() {
        assertEquals(false, IrClassBuilder().isValue)
        for (kind in allKinds) {
            assertEquals(kind != IrValueClassKind.NonValue, IrClassBuilder().apply { valueClassKind = kind }.isValue)
        }
    }

    @Test
    fun `createClass with isValue`() {
        assertSameKind(IrValueClassKind.Inline(null), createClass(isValue = true).valueClassKind)
        assertEquals(IrValueClassKind.NonValue, createClass(isValue = false).valueClassKind)
    }

    @Test
    fun `createClass with isValue passes other arguments`() {
        val klass = createClass(isValue = true)
        assertEquals(1, klass.startOffset)
        assertEquals(2, klass.endOffset)
        assertSame(source, klass.source)
        for ([flag, _] in classFlags) {
            val klassWithFlag = createClass(isValue = true, flags = setOf(flag))
            for ([name, getFlag] in classFlags) {
                assertEquals(name == flag, klassWithFlag.getFlag(), "set $flag, checked $name")
            }
        }
    }

    @Test
    fun `updateFrom of class builder copies kind`() {
        for (kind in allKinds) {
            val builder = IrClassBuilder().apply { updateFrom(buildClass(kind)) }
            assertSame(kind, builder.valueClassKind)
        }
    }

    @Test
    fun `isInlineClass and isFullValueClass follow kind`() {
        for (kind in allKinds) {
            val klass = buildClass(kind)
            assertEquals(kind is IrValueClassKind.Inline, klass.isInlineClass, "kind=$kind")
            assertEquals(kind == IrValueClassKind.Full, klass.isFullValueClass, "kind=$kind")
        }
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
