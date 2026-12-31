/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("UnstableApiUsage")

package org.jetbrains.kotlin.java.direct

import com.intellij.java.syntax.element.JavaSyntaxElementType
import org.jetbrains.kotlin.java.direct.model.JavaClassOverAst
import org.jetbrains.kotlin.java.direct.util.ConstantEvaluator
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class JavaConstantEvaluatorTest : JavaParsingTestBase() {

    /**
     * A statically imported field referenced by its bare name is resolved using the import's
     * qualifier and member name. Bare names without a static import remain unresolved.
     *
     * The stub FIR class exercises the same cross-language path as production.
     */
    @Test
    fun testStaticImportedBareFieldRoutedWithResolvedQualifier() {
        val source = """
            package test;
            import static com.example.Constants.MAX;
            class Foo {
                int x = MAX;
            }
        """.trimIndent()

        val constantsClassId = ClassId.topLevel(FqName("com.example.Constants"))
        val session = createSessionWithSymbols(
            mapOf(constantsClassId to libraryClassSymbol(constantsClassId, constProperties = mapOf("MAX" to 42)))
        )
        val parsed = parseSource(source, session)
        val tree = parsed.tree
        val classNode = tree.getChildren(parsed.root).first { tree.getType(it).toString() == "CLASS" }
        val javaClass = JavaClassOverAst(classNode, tree, parsed.context)

        val refNode = findReferenceExpression(tree, parsed.root, "MAX")
            ?: error("Could not find the 'MAX' reference expression in the parsed field initializer")

        assertEquals(42, ConstantEvaluator(javaClass).evaluate(refNode))
    }

    /**
     * A bare name that is neither a field in scope nor statically imported has no qualifier to
     * resolve it in another language, so it stays unresolved without an external lookup.
     */
    @Test
    fun testBareNameWithoutStaticImportIsNotResolvedExternally() {
        val source = """
            package test;
            class Foo {
                int x = MISSING;
            }
        """.trimIndent()

        val constantsClassId = ClassId.topLevel(FqName("com.example.Constants"))
        val session = createSessionWithSymbols(
            mapOf(constantsClassId to libraryClassSymbol(constantsClassId, constProperties = mapOf("MISSING" to 42)))
        )
        val parsed = parseSource(source, session)
        val tree = parsed.tree
        val classNode = tree.getChildren(parsed.root).first { tree.getType(it).toString() == "CLASS" }
        val javaClass = JavaClassOverAst(classNode, tree, parsed.context)

        val refNode = findReferenceExpression(tree, parsed.root, "MISSING")
            ?: error("Could not find the 'MISSING' reference expression in the parsed field initializer")

        assertEquals(null, ConstantEvaluator(javaClass).evaluate(refNode))
    }

    /**
     * A cast to a primitive type is part of a constant expression (JLS 15.29) and performs the
     * narrowing conversion of JLS 5.4, so `(byte) 300` is the constant `44` — not "no constant".
     * `byte` and `short` constants are usually written with such a cast, which is why they were the
     * two types whose initializers went missing while all the others were read correctly.
     */
    @Test
    fun testCastInConstantInitializer() {
        val source = """
            package test;
            class Consts {
                static final int LOCAL = 3;
                static final byte BYTE = (byte) 300;
                static final short SHORT = (short) 70000;
                static final char CHAR = (char) 65;
                static final int TRUNCATED = (int) 2.75;
                static final byte OF_EXPRESSION = (byte) (LOCAL * 100);
            }
        """.trimIndent()

        val javaClass = parseFirstClass(source)
        fun constantOf(name: String): Any? {
            val field = javaClass.fields.first { it.name.asString() == name }
            assertTrue(field.hasConstantNotNullInitializer) { "$name must be a compile-time constant" }
            return field.initializerValue
        }

        assertEquals(44.toByte(), constantOf("BYTE"))
        assertEquals(4464.toShort(), constantOf("SHORT"))
        assertEquals('A', constantOf("CHAR"))
        assertEquals(2, constantOf("TRUNCATED"))
        assertEquals(44.toByte(), constantOf("OF_EXPRESSION"))
    }

    @Test
    fun testCommentsInFieldInitializersAreIgnored() {
        val source = """
            class Consts {
                static final int ADD = 1 /* one */ + 2;
                static final int INITIALIZER = /* comment */ 10;
            }
        """.trimIndent()

        val fields = parseFirstClass(source).fields.associateBy { it.name.asString() }
        val add = fields.getValue("ADD")
        assertTrue(add.hasConstantNotNullInitializer)
        assertEquals(3, add.initializerValue)

        val initializer = fields.getValue("INITIALIZER")
        assertTrue(initializer.hasConstantNotNullInitializer)
        assertEquals(10, initializer.initializerValue)
    }

    @Test
    fun testConstantExpressionClassificationRejectsUnsupportedOperatorsAndCastTypes() {
        val source = """
            class Consts {
                static int mutable;
                static final String STRING_CAST = (String) "value";
                static final Object OBJECT_CAST = (Object) "value";
                static final int PREFIX_INCREMENT = ++mutable;
            }
        """.trimIndent()

        val javaClass = parseFirstClass(source)
        val fields = javaClass.fields.associateBy { it.name.asString() }

        assertTrue(fields.getValue("STRING_CAST").hasConstantNotNullInitializer)
        assertEquals("value", fields.getValue("STRING_CAST").initializerValue)
        assertFalse(fields.getValue("OBJECT_CAST").hasConstantNotNullInitializer)
        assertFalse(fields.getValue("PREFIX_INCREMENT").hasConstantNotNullInitializer)
    }

    @Test
    fun testQualifiedNonConstantFieldReferenceIsNotConstant() {
        val source = """
            class Consts {
                static String NAME;
                static final String VALUE = Consts.NAME;
            }
        """.trimIndent()

        val field = parseFirstClass(source).fields.single { it.name.asString() == "VALUE" }

        assertFalse(field.hasConstantNotNullInitializer)
        assertEquals(null, field.initializerValue)
    }

    @Test
    fun testNestedTypeInFieldInitializerUsesCurrentClassContext() {
        val source = """
            package p;
            class Outer {
                static class Defaults {
                    static final int SIZE = 1;
                }
                static final int DEFAULT_SIZE = Defaults.SIZE;
            }
        """.trimIndent()

        val javaClass = parseFirstClass(source)
        val field = javaClass.fields.single { it.name.asString() == "DEFAULT_SIZE" }

        assertTrue(field.hasConstantNotNullInitializer)
        assertEquals(1, field.initializerValue)
    }

    @Test
    fun testTextBlockConstantInitializer() {
        val textBlock =
            "\"\"\"\n                first\n                second\\s   \n                third\\\n                  fourth\n                \"\"\""
        val javaClass = parseFirstClass("class Foo { static final String TEXT = $textBlock; }")
        val field = javaClass.fields.first { it.name.asString() == "TEXT" }

        assertTrue(field.hasConstantNotNullInitializer)
        assertEquals("first\nsecond \nthird  fourth\n", field.initializerValue)
    }

    @Test
    fun testTextBlockStripsUnicodeWhitespace() {
        val textBlock = "\"\"\"\n\u2003  foo\u2003\n\u2003  bar\n\u2003  \"\"\""
        val javaClass = parseFirstClass("class Foo { static final String TEXT = $textBlock; }")
        val field = javaClass.fields.first { it.name.asString() == "TEXT" }

        assertTrue(field.hasConstantNotNullInitializer)
        assertEquals("foo\nbar\n", field.initializerValue)
    }

    @Test
    fun testTextBlockWithCrLfAndEscapedDelimiter() {
        val textBlock = "\"\"\"\r\n  foo\r\n  \\\"\"\"bar\\\"\"\"\r\n  \"\"\""
        val javaClass = parseFirstClass("class Foo { static final String TEXT = $textBlock; }")
        val field = javaClass.fields.first { it.name.asString() == "TEXT" }

        assertTrue(field.hasConstantNotNullInitializer)
        assertEquals("foo\n\"\"\"bar\"\"\"\n", field.initializerValue)
    }


    @Test
    fun testIntegralDivisionByZeroIsNotConstant() {
        val source = """
            class Foo {
                static final int DIV = 1 /* one */ / 0;
                static final long REM = 1L % 0L;
                static final double DOUBLE_DIV = 1.0 / 0;
            }
        """.trimIndent()

        val fields = parseFirstClass(source).fields.associateBy { it.name.asString() }

        assertEquals(null, fields.getValue("DIV").initializerValue)
        assertEquals(null, fields.getValue("REM").initializerValue)
        assertEquals(Double.POSITIVE_INFINITY, fields.getValue("DOUBLE_DIV").initializerValue)
    }

    @Test
    fun testIntegerLiteralsWithTopBitSet() {
        assertConstants(
            mapOf(
                "HEX" to -1,
                "HEX_MIN" to Int.MIN_VALUE,
                "BINARY" to Int.MIN_VALUE,
                "OCTAL" to -1,
                "DECIMAL_MIN" to Int.MIN_VALUE,
                "MAX" to Int.MAX_VALUE,
                "WIDENED" to -1L,
                "MASKED" to 0xFFL,
                "LONG_HEX" to -1L,
                "LONG_HEX_MIN" to Long.MIN_VALUE,
                "LONG_OCTAL" to -1L,
                "LONG_DECIMAL_MIN" to Long.MIN_VALUE,
                "TOO_LARGE" to null,
                "NOT_OCTAL" to null,
            ),
            """
            class Consts {
                static final int HEX = 0xFFFFFFFF;
                static final int HEX_MIN = 0x80000000;
                static final int BINARY = 0b1000_0000_0000_0000_0000_0000_0000_0000;
                static final int OCTAL = 037777777777;
                static final int DECIMAL_MIN = -2147483648;
                static final int MAX = 0x7fff_ffff;
                static final long WIDENED = 0xFFFFFFFF;
                static final long MASKED = 0xFFFFFFFF & 0xFFL;
                static final long LONG_HEX = 0xFFFFFFFFFFFFFFFFL;
                static final long LONG_HEX_MIN = 0x8000000000000000L;
                static final long LONG_OCTAL = 01777777777777777777777L;
                static final long LONG_DECIMAL_MIN = -9223372036854775808L;
                static final int TOO_LARGE = 0x1FFFFFFFF;
                static final int NOT_OCTAL = 09;
            }
            """.trimIndent()
        )
    }

    @Test
    fun testOctalAndUnicodeEscapes() {
        assertConstants(
            mapOf(
                "SPACE" to "a b",
                "OCTAL_TWO_DIGITS" to "\u00200",
                "OCTAL_MAX" to "\u00ff",
                "OCTAL_THEN_DIGIT" to "\u00018",
                "MULTIPLE_U" to "AB",
                "ESCAPED_BACKSLASH" to "\\u0041",
                "TRANSLATED_FIRST" to "\n",
                "CHAR" to 'A',
                "QUOTE" to '\'',
                "OCTAL_CHAR" to '\u00ff',
            ),
            """
            class Consts {
                static final String SPACE = "a\sb";
                static final String OCTAL_TWO_DIGITS = "\400";
                static final String OCTAL_MAX = "\377";
                static final String OCTAL_THEN_DIGIT = "\18";
                static final String MULTIPLE_U = "\uu0041\uuuu0042";
                static final String ESCAPED_BACKSLASH = "\\u0041";
                static final String TRANSLATED_FIRST = "\u005cn";
                static final char CHAR = '\uu0041';
                static final char QUOTE = '\u005c'';
                static final char OCTAL_CHAR = '\377';
            }
            """.trimIndent()
        )
    }

    @Test
    fun testShiftHasTypeOfLeftOperand() {
        assertConstants(
            mapOf<String, Any?>(
                "LEFT" to 2,
                "RIGHT" to -4,
                "UNSIGNED" to 15,
                "LONG_LEFT" to 8589934592L,
                "LONG_UNSIGNED" to 15L,
                "BYTE_LEFT" to 2,
            ),
            """
            class Consts {
                static final int LEFT = 1 << 33L;
                static final int RIGHT = -8 >> 33L;
                static final int UNSIGNED = -1 >>> 60L;
                static final long LONG_LEFT = 1L << 33;
                static final long LONG_UNSIGNED = -1L >>> 60;
                static final int BYTE_LEFT = (byte) 1 << 33L;
            }
            """.trimIndent()
        )
    }

    @Test
    fun testConditionalAndStringEquality() {
        assertConstants(
            mapOf(
                "SELECTED" to 1,
                "NESTED" to 20,
                "STRING" to "a",
                "CHAR_WITH_SMALL_INT" to "a",
                "CHAR_WITH_LARGE_INT" to "97",
                "INT_WITH_DOUBLE" to "1.0",
                "EQUAL" to true,
                "NOT_EQUAL" to true,
                "BYTE_WITH_SHORT" to "1",
                "BYTE_WITH_CHAR" to "97",
                "NOT_SELECTED_IS_NOT_CONSTANT" to null,
                "MIXED" to null,
            ),
            """
            class Consts {
                static final int SELECTED = true ? 1 : 2;
                static final int NESTED = SELECTED > 1 ? 10 : SELECTED == 1 ? 20 : 30;
                static final String STRING = SELECTED > 0 ? "a" : "b";
                static final String CHAR_WITH_SMALL_INT = "" + (true ? 'a' : 0);
                static final String CHAR_WITH_LARGE_INT = "" + (true ? 'a' : 100000);
                static final String INT_WITH_DOUBLE = "" + (true ? 1 : 2.0);
                static final boolean EQUAL = "a" == "a";
                static final boolean NOT_EQUAL = "a" != "b";
                static final String BYTE_WITH_SHORT = "" + (true ? (byte) 1 : (short) 2);
                static final String BYTE_WITH_CHAR = "" + (false ? (byte) 1 : 'a');
                static final int NOT_SELECTED_IS_NOT_CONSTANT = true ? 1 : 1 / 0;
                static final String MIXED = "" + (true ? "a" : 1);
            }
            """.trimIndent()
        )
    }

    private fun assertConstants(expected: Map<String, Any?>, source: String) {
        val fields = parseFirstClass(source).fields.associateBy { it.name.asString() }
        assertEquals(expected, fields.mapValues { it.value.initializerValue })
    }

    private fun findReferenceExpression(tree: LightSyntaxTree, node: LightNode, text: String): LightNode? {
        if (tree.getType(node) == JavaSyntaxElementType.REFERENCE_EXPRESSION && tree.getText(node).toString() == text) {
            return node
        }
        for (child in tree.getChildren(node)) {
            findReferenceExpression(tree, child, text)?.let { return it }
        }
        return null
    }
}
