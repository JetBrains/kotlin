/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.ir.declarations

import org.jetbrains.kotlin.DeprecatedCompilerApi
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.FullValueClassRepresentation
import org.jetbrains.kotlin.descriptors.InlineClassRepresentation
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.SourceElement
import org.jetbrains.kotlin.descriptors.SourceFile
import org.jetbrains.kotlin.descriptors.ValueClassRepresentation
import org.jetbrains.kotlin.ir.TestIrBuiltins
import org.jetbrains.kotlin.ir.builders.declarations.IrClassBuilder
import org.jetbrains.kotlin.ir.builders.declarations.buildClass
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
    private val inlineRepresentation: ValueClassRepresentation<IrSimpleType> =
        InlineClassRepresentation(Name.identifier("value"), TestIrBuiltins.intType as IrSimpleType)

    private val fullRepresentation: ValueClassRepresentation<IrSimpleType> =
        FullValueClassRepresentation(listOf(Name.identifier("value") to TestIrBuiltins.intType as IrSimpleType))

    private val kindsOfRepresentations = listOf(inlineRepresentation to IrValueClassKind.INLINE, fullRepresentation to IrValueClassKind.FULL)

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

    private fun buildClass(kind: IrValueClassKind = IrValueClassKind.NON_VALUE): IrClass =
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
        assertEquals(IrValueClassKind.NON_VALUE, klass.valueClassKind)
        assertNull(klass.valueClassRepresentation)
        assertEquals(false, klass.isValue)
    }

    @Test
    fun `setting non-null representation sets matching kind`() {
        for (kind in IrValueClassKind.entries) {
            val inlineClass = buildClass(kind).apply { valueClassRepresentation = inlineRepresentation }
            assertEquals(IrValueClassKind.INLINE, inlineClass.valueClassKind, "kind=$kind")
            assertSame(inlineRepresentation, inlineClass.valueClassRepresentation)

            val fullValueClass = buildClass(kind).apply { valueClassRepresentation = fullRepresentation }
            assertEquals(IrValueClassKind.FULL, fullValueClass.valueClassKind, "kind=$kind")
            assertSame(fullRepresentation, fullValueClass.valueClassRepresentation)
        }
    }

    @Test
    fun `setting representation to null keeps kind`() {
        for (kind in IrValueClassKind.entries) {
            val klass = buildClass(kind).apply { valueClassRepresentation = null }
            assertEquals(kind, klass.valueClassKind)
            assertNull(klass.valueClassRepresentation)
        }
        val klass = buildClass().apply { valueClassRepresentation = fullRepresentation }
        klass.valueClassRepresentation = null
        assertEquals(IrValueClassKind.FULL, klass.valueClassKind)
    }

    @Test
    fun `setting matching kind keeps representation`() {
        for ([representation, kind] in kindsOfRepresentations) {
            val klass = buildClass().apply { valueClassRepresentation = representation }
            klass.valueClassKind = kind
            assertEquals(kind, klass.valueClassKind)
            assertSame(representation, klass.valueClassRepresentation)
        }
    }

    @Test
    fun `setting kind that does not match representation removes it`() {
        for (representation in listOf(inlineRepresentation, fullRepresentation)) {
            for (kind in IrValueClassKind.entries) {
                val klass = buildClass().apply { valueClassRepresentation = representation }
                if (klass.valueClassKind == kind) continue
                klass.valueClassKind = kind
                assertEquals(kind, klass.valueClassKind)
                assertNull(klass.valueClassRepresentation, "kind=$kind")
            }
        }
    }

    @Test
    fun `kind set back to inline after regular has no representation`() {
        val klass = buildClass().apply { valueClassRepresentation = inlineRepresentation }
        klass.valueClassKind = IrValueClassKind.NON_VALUE
        klass.valueClassKind = IrValueClassKind.INLINE
        assertEquals(IrValueClassKind.INLINE, klass.valueClassKind)
        assertNull(klass.valueClassRepresentation)
    }

    @Test
    fun `isValue getter is true for value class of any kind`() {
        assertEquals(false, buildClass(IrValueClassKind.NON_VALUE).isValue)
        assertEquals(true, buildClass(IrValueClassKind.INLINE).isValue)
        assertEquals(true, buildClass(IrValueClassKind.FULL).isValue)
    }

    @Test
    fun `setting isValue to true makes regular class inline and keeps kind of value class`() {
        assertEquals(IrValueClassKind.INLINE, buildClass(IrValueClassKind.NON_VALUE).apply { isValue = true }.valueClassKind)
        assertEquals(IrValueClassKind.INLINE, buildClass(IrValueClassKind.INLINE).apply { isValue = true }.valueClassKind)
        assertEquals(IrValueClassKind.FULL, buildClass(IrValueClassKind.FULL).apply { isValue = true }.valueClassKind)

        val klass = buildClass().apply { valueClassRepresentation = fullRepresentation }
        klass.isValue = true
        assertEquals(IrValueClassKind.FULL, klass.valueClassKind)
        assertSame(fullRepresentation, klass.valueClassRepresentation)
    }

    @Test
    fun `representation set after isValue defines kind`() {
        for ([representation, kind] in kindsOfRepresentations) {
            val klass = buildClass().apply { isValue = true }
            klass.valueClassRepresentation = representation
            assertEquals(kind, klass.valueClassKind)

            val builtWithIsValue = IrFactoryImpl.buildClass {
                name = Name.identifier("Test")
                isValue = true
            }
            builtWithIsValue.valueClassRepresentation = representation
            assertEquals(kind, builtWithIsValue.valueClassKind)

            val createdWithIsValue = createClass(isValue = true)
            createdWithIsValue.valueClassRepresentation = representation
            assertEquals(kind, createdWithIsValue.valueClassKind)
        }
    }

    @Test
    fun `setting isValue to false makes class regular and removes representation`() {
        for (representation in listOf(inlineRepresentation, fullRepresentation)) {
            val klass = buildClass().apply { valueClassRepresentation = representation }
            klass.isValue = false
            assertEquals(IrValueClassKind.NON_VALUE, klass.valueClassKind)
            assertNull(klass.valueClassRepresentation)
        }
        assertEquals(IrValueClassKind.NON_VALUE, buildClass(IrValueClassKind.NON_VALUE).apply { isValue = false }.valueClassKind)
    }

    @Test
    fun `isValue of class builder`() {
        fun builder(kind: IrValueClassKind) = IrClassBuilder().apply { valueClassKind = kind }

        assertEquals(false, IrClassBuilder().isValue)
        assertEquals(true, builder(IrValueClassKind.INLINE).isValue)
        assertEquals(true, builder(IrValueClassKind.FULL).isValue)

        assertEquals(IrValueClassKind.INLINE, builder(IrValueClassKind.NON_VALUE).apply { isValue = true }.valueClassKind)
        assertEquals(IrValueClassKind.INLINE, builder(IrValueClassKind.INLINE).apply { isValue = true }.valueClassKind)
        assertEquals(IrValueClassKind.FULL, builder(IrValueClassKind.FULL).apply { isValue = true }.valueClassKind)
        for (kind in IrValueClassKind.entries) {
            assertEquals(IrValueClassKind.NON_VALUE, builder(kind).apply { isValue = false }.valueClassKind)
        }
    }

    @Test
    fun `createClass with isValue`() {
        assertEquals(IrValueClassKind.INLINE, createClass(isValue = true).valueClassKind)
        assertEquals(IrValueClassKind.NON_VALUE, createClass(isValue = false).valueClassKind)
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
        for (kind in IrValueClassKind.entries) {
            val builder = IrClassBuilder().apply { updateFrom(buildClass(kind)) }
            assertEquals(kind, builder.valueClassKind)
        }
    }

    @Test
    fun `isInlineClass and isFullValueClass follow kind of class without representation`() {
        for (kind in IrValueClassKind.entries) {
            val klass = buildClass(kind)
            assertEquals(kind == IrValueClassKind.INLINE, klass.isInlineClass, "kind=$kind")
            assertEquals(kind == IrValueClassKind.FULL, klass.isFullValueClass, "kind=$kind")
        }
    }

    @Test
    fun `deep copy keeps kind of expect value class without representation`() {
        for (kind in IrValueClassKind.entries) {
            val klass = IrFactoryImpl.buildClass {
                name = Name.identifier("Test")
                valueClassKind = kind
                isExpect = true
            }
            val copy = klass.deepCopyWithSymbols()
            assertEquals(kind, copy.valueClassKind)
            assertNull(copy.valueClassRepresentation)
        }
    }

    @Test
    fun `deep copy keeps kind and representation of value class`() {
        for ([representation, kind] in kindsOfRepresentations) {
            val klass = buildClass().apply { valueClassRepresentation = representation }
            val copy = klass.deepCopyWithSymbols()
            assertEquals(kind, copy.valueClassKind)
            assertEquals(representation.underlyingPropertyNamesToTypes, copy.valueClassRepresentation?.underlyingPropertyNamesToTypes)
        }
    }
}
