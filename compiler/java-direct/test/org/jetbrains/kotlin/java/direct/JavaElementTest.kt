/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:Suppress("UnstableApiUsage")

package org.jetbrains.kotlin.java.direct

import com.intellij.java.syntax.element.JavaSyntaxElementType
import com.intellij.java.syntax.element.JavaSyntaxTokenType
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.KtSourceElementKind
import org.jetbrains.kotlin.java.direct.parse.parseJavaToLightTree
import org.jetbrains.kotlin.kmp.tree.LightNode
import org.jetbrains.kotlin.kmp.tree.LightSyntaxTree
import org.jetbrains.kotlin.syntax.KmpSourceElement
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

/**
 * Verifies that a [KmpSourceElement] over a node of the Java [LightSyntaxTree] has exact offsets and text,
 * as required for populating `source` on java-direct FIR declarations.
 */
class JavaElementTest {

    private val source = """
        class A {
            int field;
            A() {}
            void method() {}
        }
    """.trimIndent()

    private fun parse(text: String): LightSyntaxTree = parseJavaToLightTree(text, 0)

    private fun LightSyntaxTree.firstClass(): LightNode =
        getChildrenByType(getRoot(), JavaSyntaxElementType.CLASS).first()

    private fun LightSyntaxTree.sourceElement(node: LightNode, kind: KtSourceElementKind = KtRealSourceElementKind): KmpSourceElement =
        KmpSourceElement(node, this, kind = kind)

    @Test
    fun testClassSourceOffsetsAndText() {
        val tree = parse(source)
        val classNode = tree.firstClass()
        val element = tree.sourceElement(classNode)

        assertEquals(source.indexOf("class A"), element.startOffset)
        assertEquals(source.length, element.endOffset)
        assertEquals(source.substring(element.startOffset, element.endOffset), element.text.toString())
    }

    @Test
    fun testFieldMethodConstructorSources() {
        val tree = parse(source)
        val classNode = tree.firstClass()

        val field = tree.getChildrenByType(classNode, JavaSyntaxElementType.FIELD).single()
        val methods = tree.getChildrenByType(classNode, JavaSyntaxElementType.METHOD)
        // In IJ Java syntax both the constructor and the regular method are METHOD nodes.
        assertEquals(2, methods.size)

        for (node in listOf(field) + methods) {
            val element = tree.sourceElement(node)
            assertEquals(tree.getStartOffset(node), element.startOffset)
            assertEquals(tree.getEndOffset(node), element.endOffset)
            assertEquals(source.substring(element.startOffset, element.endOffset), element.text.toString())
        }

        val fieldElement = tree.sourceElement(field)
        assertEquals("int field;", fieldElement.text.toString())
    }

    @Test
    fun testTreeNavigation() {
        val tree = parse(source)
        val classNode = tree.firstClass()
        val element = tree.sourceElement(classNode)

        // The element refers to the tree and the node directly, so the tree can be navigated from it.
        assertSame(tree, element.tree)
        assertEquals(classNode, element.node)
        assertEquals(tree.getRoot().index, tree.getParent(element.node)?.index)
        assertEquals(source, tree.getText(tree.getRoot()).toString())
        assertNull(tree.getParent(tree.getRoot()))
    }

    @Test
    fun testSharedTreeAndDistinctness() {
        val tree = parse(source)
        val classNode = tree.firstClass()
        val field = tree.getChildrenByType(classNode, JavaSyntaxElementType.FIELD).single()

        val classElement = tree.sourceElement(classNode)
        val fieldElement = tree.sourceElement(field)

        // All elements from one file refer to the same tree.
        assertSame(classElement.tree, fieldElement.tree)

        // Distinct nodes -> non-equal source elements.
        assertNotEquals(classElement, fieldElement)

        // Same node, same kind -> equal; different kind -> non-equal but same underlying node.
        val classElementAgain = tree.sourceElement(classNode)
        assertEquals(classElement, classElementAgain)

        val fakeKindElement = tree.sourceElement(classNode, KtFakeSourceElementKind.ImplicitConstructor)
        assertNotEquals(classElement, fakeKindElement)
        assertEquals(classElement.node, fakeKindElement.node)
    }

    @Test
    fun testIdentifierTokenSource() {
        val tree = parse(source)
        val classNode = tree.firstClass()
        val identifier = tree.findChildByType(classNode, JavaSyntaxTokenType.IDENTIFIER)!!
        val element = tree.sourceElement(identifier)
        assertEquals("A", element.text.toString())
    }

    @Test
    fun testSourceIsNotKotlin() {
        val tree = parse(source)
        assertFalse(tree.isKotlin)
        assertFalse(tree.sourceElement(tree.firstClass()).isKotlin)
        assertFalse(tree.sourceElement(tree.firstClass(), KtFakeSourceElementKind.ImplicitConstructor).isKotlin)
    }
}
