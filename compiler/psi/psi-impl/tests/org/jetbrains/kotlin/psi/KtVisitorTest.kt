/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.psi

import com.intellij.psi.PsiComment
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiWhiteSpace
import org.jetbrains.kotlin.lexer.KtTokens
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class KtVisitorTest : KotlinTestWithEnvironment() {
    @Test
    fun testTopLevelFunctionContextVisiting() {
        doTestContextReceiverVisiting("""context(String, Int) fun foo() {}""")
    }

    @Test
    fun testMemberFunctionContextVisiting() {
        doTestContextReceiverVisiting("""class Foo { context(String, Int) fun foo() {} }""")
    }

    @Test
    fun testClassContextVisiting() {
        doTestContextReceiverVisiting("""context(String, Int) class Foo""")
    }

    @Test
    fun testFunctionalParameterContextVisiting() {
        doTestContextReceiverVisiting("""fun foo(fn: context(String, Int) () -> Unit) {}""")
    }

    @Test
    fun testImportAliasVisiting() {
        val file = KtPsiFactory(project).createFile("""import foo.Bar as Baz""")
        val calledMethods = mutableListOf<String>()
        file.accept(object : KtTreeVisitorVoid() {
            override fun visitImportAlias(importAlias: KtImportAlias) {
                calledMethods += "visitImportAlias"
                super.visitImportAlias(importAlias)
            }

            override fun visitKtElement(element: KtElement) {
                if (element is KtImportAlias) {
                    calledMethods += "visitKtElement"
                }

                super.visitKtElement(element)
            }
        })

        assertEquals(listOf("visitImportAlias", "visitKtElement"), calledMethods)
    }

    @Test
    fun testFileAnnotationListAndUseSiteTargetVisiting() {
        val file = KtPsiFactory(project).createFile("""@file:Suppress("foo")""")
        val calledMethods = mutableListOf<String>()
        file.accept(object : KtTreeVisitorVoid() {
            override fun visitFileAnnotationList(fileAnnotationList: KtFileAnnotationList) {
                calledMethods += "visitFileAnnotationList"
                super.visitFileAnnotationList(fileAnnotationList)
            }

            override fun visitAnnotationUseSiteTarget(annotationTarget: KtAnnotationUseSiteTarget) {
                calledMethods += "visitAnnotationUseSiteTarget"
                super.visitAnnotationUseSiteTarget(annotationTarget)
            }
        })

        assertEquals(listOf("visitFileAnnotationList", "visitAnnotationUseSiteTarget"), calledMethods)
    }

    @Test
    fun testBackingFieldAndInterpolationPrefixVisiting() {
        val file = KtPsiFactory(project).createFile(
            """
            val foo: Any
                field = $$"bar"
            """.trimIndent()
        )

        val calledMethods = mutableListOf<String>()
        file.accept(object : KtTreeVisitorVoid() {
            override fun visitBackingField(backingField: KtBackingField) {
                calledMethods += "visitBackingField"
                super.visitBackingField(backingField)
            }

            override fun visitStringInterpolationPrefix(prefix: KtStringInterpolationPrefix) {
                calledMethods += "visitStringInterpolationPrefix"
                super.visitStringInterpolationPrefix(prefix)
            }
        })

        assertEquals(listOf("visitBackingField", "visitStringInterpolationPrefix"), calledMethods)
    }

    @Test
    fun testHiddenTokensInStringConcatenation() {
        val expectedComments = listOf("/* Block comment before plus */", "/* Block comment after plus */", "// Line comment")

        val code = """val s = "s1" ${expectedComments[0]} + ${expectedComments[1]} "s2" + ${expectedComments[2]}
            |"s3"""".trimMargin()

        val actualComments = mutableListOf<String>()
        var insideStringConcatenation = false
        var actualWhitespaceCount = 0
        var actualPlusOperatorCount = 0

        val ktElement = KtPsiFactory(project).createFile(code)
        ktElement.accept(object : KtTreeVisitorVoid() {
            override fun visitElement(element: PsiElement) {
                when (element) {
                    is KtStringTemplateExpression -> {
                        insideStringConcatenation = true
                    }
                    is KtOperationReferenceExpression -> {
                        if (element.operationSignTokenType == KtTokens.PLUS) {
                            actualPlusOperatorCount++
                        }
                    }
                    else -> {
                        super.visitElement(element)
                    }
                }
            }

            override fun visitComment(comment: PsiComment) {
                actualComments.add(comment.text)
            }

            override fun visitWhiteSpace(space: PsiWhiteSpace) {
                if (insideStringConcatenation) {
                    actualWhitespaceCount++
                }
            }
        })

        assertEquals(expectedComments, actualComments)
        assertEquals(7, actualWhitespaceCount)
        assertEquals(2, actualPlusOperatorCount)
    }

    private fun doTestContextReceiverVisiting(code: String) {
        val ktElement = KtPsiFactory(project).createFile(code)
        var contextParameterListVisited = false
        var contextReceiverListVisited = false
        ktElement.accept(object : KtTreeVisitorVoid() {
            override fun visitContextParameterList(contextParameterList: KtContextParameterList) {
                contextParameterListVisited = true
            }

            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            override fun visitContextReceiverList(contextReceiverList: KtContextReceiverList) {
                contextReceiverListVisited = true
            }
        })

        assert(contextParameterListVisited && contextReceiverListVisited) {
            """
            Context parameter list was not visited:

            $code
            
            """.trimIndent()
        }
    }
}
