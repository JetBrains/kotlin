/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test

import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.analysis.api.KaConstantInitializerValue
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.expressions.expressionType
import org.jetbrains.kotlin.analysis.api.packages.findPackage
import org.jetbrains.kotlin.analysis.api.rendering.*
import org.jetbrains.kotlin.analysis.api.scopes.declaredMemberScope
import org.jetbrains.kotlin.analysis.api.scopes.staticDeclaredMemberScope
import org.jetbrains.kotlin.analysis.api.session.analyze
import org.jetbrains.kotlin.analysis.api.symbols.*
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaNamedSymbol
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.withNullability
import org.jetbrains.kotlin.analysis.low.level.api.fir.test.configurators.LLSourceLikeTestConfigurator
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiExecutionTest
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.psi.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertEquals
import org.jetbrains.kotlin.analysis.api.symbols.findPackage as findPackageSymbol

class RendererExecutionTest : AbstractAnalysisApiExecutionTest("testData/renderer") {
    override val configurator = LLSourceLikeTestConfigurator()

    @Test
    fun allowedKeywords(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.AllowedKeywords) { keyword ->
                    keyword != KtTokens.SUSPEND_KEYWORD && keyword != KtTokens.PROTECTED_KEYWORD
                }
            }

            assertEquals(
                """
                abstract class Base {
                    abstract fun compute(): Int
                }
                """.trimIndent(),
                renderer.renderToString(mainFile.declaration("Base").symbol),
            )
        }
    }

    @Test
    fun modifiers(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.Modifiers) { symbol, modifiers ->
                    // A constructor has no modality of its own, so `final` would make the implicit primary constructor explicit.
                    if (symbol is KaConstructorSymbol) return@set modifiers
                    modifiers.filterNot { it == KtTokens.OPEN_KEYWORD } + KtTokens.FINAL_KEYWORD
                }
            }

            assertEquals(
                """
                final class Base {
                    final fun action()
                }
                """.trimIndent(),
                renderer.renderToString(mainFile.declaration("Base").symbol),
            )
        }
    }

    @Test
    fun primaryConstructorKeyword(mainFile: KtFile) {
        analyze(mainFile) {
            // Drops everything which makes a primary constructor need the `constructor` keyword.
            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.Annotations) { _ -> emptyList() }
                set(KaRenderingOption.Modifiers) { _, modifiers ->
                    modifiers.filterNot { it == KtTokens.ACTUAL_KEYWORD || it == KtTokens.PRIVATE_KEYWORD }
                }
            }

            assertEquals("class Actual", renderer.renderToString(mainFile.declaration("Actual").symbol))
            assertEquals("class Private(x: Int)", renderer.renderToString(mainFile.declaration("Private").symbol))
            assertEquals("class Annotated", renderer.renderToString(mainFile.declaration("Annotated").symbol))
            assertEquals("class Kept internal constructor()", renderer.renderToString(mainFile.declaration("Kept").symbol))
        }
    }

    @Test
    fun typeTransformation(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.TypeTransformation) { type -> type.withNullability(false) }
            }

            assertEquals(
                "fun describe(value: String, numbers: List<Int>): Int",
                renderer.renderToString(mainFile.declaration("describe").symbol),
            )
        }
    }

    @Test
    fun annotationFilter(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.Annotations) { annotated ->
                    annotated.annotations.filter { it.classId?.shortClassName?.asString() != "Dropped" }
                }
            }

            assertEquals(
                """
                @Kept
                fun annotated()
                """.trimIndent(),
                renderer.renderToString(mainFile.declaration("annotated").symbol),
            )
        }
    }

    @Test
    fun annotationsInline(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.AnnotationsOnNewLine) { _ -> false }
            }

            assertEquals(
                """
                @Anno class Marked {
                    @Anno fun member()
                }
                """.trimIndent(),
                renderer.renderToString(mainFile.declaration("Marked").symbol),
            )
        }
    }

    @Test
    fun contextParametersInline(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.ContextParametersOnNewLine) { _ -> false }
            }

            assertEquals(
                "context(scope: Scope) fun action()",
                renderer.renderToString(mainFile.declaration("action").symbol),
            )
        }
    }

    @Test
    fun classMemberOrigins(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = alphabeticallyOrderingRenderer {
                set(KaRenderingOption.ExcludedClassMemberOrigins, emptySet())
            }

            // `equals`, `hashCode`, and `toString` are not part of the declared member scope, so only `copy` and the `componentN`
            // functions appear among the generated members.
            assertEquals(
                """
                data class Point(val x: Int, val y: Int) {
                    fun copy(x: Int = ..., y: Int = ...): Point

                    operator fun component1(): Int

                    operator fun component2(): Int
                }
                """.trimIndent(),
                renderer.renderToString(mainFile.declaration("Point").symbol),
            )
        }
    }

    @Test
    fun classMembers(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = alphabeticallyOrderingRenderer {
                set(KaRenderingOption.ClassMembers) { classSymbol ->
                    classSymbol.declaredMemberScope.callables.filterIsInstance<KaNamedFunctionSymbol>().toList()
                }
            }

            assertEquals(
                """
                class Mixed {
                    fun first()

                    fun second()
                }
                """.trimIndent(),
                renderer.renderToString(mainFile.declaration("Mixed").symbol),
            )
        }
    }

    @Test
    fun classMemberOrdering(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.ClassMemberOrdering) { first, second ->
                    -KaRenderer.default.renderToString(first).compareTo(KaRenderer.default.renderToString(second))
                }
            }

            assertEquals(
                """
                class Ordered {
                    val gamma: Int

                    fun beta()

                    fun alpha()
                }
                """.trimIndent(),
                renderer.renderToString(mainFile.declaration("Ordered").symbol),
            )
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun standaloneSymbols(mainFile: KtFile) {
        analyze(mainFile) {
            val container = mainFile.declaration("container").symbol as KaNamedFunctionSymbol
            assertEquals("T : CharSequence", KaRenderer.default.renderToString(container.typeParameters.single()))
            assertEquals("parameter: String", KaRenderer.default.renderToString(container.valueParameters[0]))
            assertEquals("vararg rest: Int", KaRenderer.default.renderToString(container.valueParameters[1]))

            val extension = mainFile.declaration("extension").symbol as KaNamedFunctionSymbol
            assertEquals("String.", KaRenderer.default.renderToString(extension.receiverParameter!!))

            val locals = PsiTreeUtil.findChildrenOfType(mainFile, KtProperty::class.java).filter { it.isLocal }
            assertEquals("lateinit var mutable: String", KaRenderer.default.renderToString(locals.single { it.name == "mutable" }.symbol))
            assertEquals("val immutable: Int", KaRenderer.default.renderToString(locals.single { it.name == "immutable" }.symbol))

            val lambda = PsiTreeUtil.findChildOfType(mainFile, KtLambdaExpression::class.java)!!
            assertEquals("fun (value: Int): Int", KaRenderer.default.renderToString(lambda.functionLiteral.symbol))

            val property = (mainFile.declaration("WithField").symbol as KaNamedClassSymbol)
                .declaredMemberScope.callables.filterIsInstance<KaKotlinPropertySymbol>().single()
            assertEquals("field: Int", KaRenderer.default.renderToString(property.backingFieldSymbol!!))

            assertEquals("package kotlin", KaRenderer.default.renderToString(findPackageSymbol(FqName("kotlin"))!!))

            val javaHolder = findClass(ClassId.topLevel(FqName("JavaHolder")))!!
            val javaFields = (javaHolder.declaredMemberScope.callables + javaHolder.staticDeclaredMemberScope.callables)
                .filterIsInstance<KaJavaFieldSymbol>()
                .associateBy { it.name.asString() }
            // The type of `CONSTANT` is non-flexible, as a `static final` field with a constant initializer is enhanced to non-null.
            assertEquals("val CONSTANT: String", KaRenderer.default.renderToString(javaFields.getValue("CONSTANT")))
            assertEquals("var mutableText: String!", KaRenderer.default.renderToString(javaFields.getValue("mutableText")))
            // The Java `protected` maps to the protected-and-package visibility, which has no Kotlin modifier, so it is not rendered.
            assertEquals("var counter: Int", KaRenderer.default.renderToString(javaFields.getValue("counter")))
        }
    }

    @Test
    fun directRendering(mainFile: KtFile) {
        analyze(mainFile) {
            val provide = mainFile.declaration("provide").symbol as KaNamedFunctionSymbol
            assertEquals("List<String>?", KaRenderer.default.renderToString(provide.returnType))

            val answer = mainFile.declaration("ANSWER").symbol as KaKotlinPropertySymbol
            val initializer = answer.initializer as KaConstantInitializerValue

            val output = KaRenderingOutput.plainString()
            KaRenderer.default.render(initializer.constant, KaPiece.ConstantValue, output)

            assertEquals("42", output.toString())
        }
    }

    @Test
    fun nonDenotableTypes(mainFile: KtFile) {
        analyze(mainFile) {
            val locals = PsiTreeUtil.findChildrenOfType(mainFile, KtProperty::class.java).filter { it.isLocal }
            val capturedType = locals.single { it.name == "capturedResult" }.initializer!!.expressionType!!
            val intersectionType = locals.single { it.name == "intersectionResult" }.initializer!!.expressionType!!

            assertEquals("Captured(out Number)", KaRenderer.default.renderToString(capturedType))
            assertEquals("Comparable<*> & Number", KaRenderer.default.renderToString(intersectionType))

            val approximatingRenderer = KaRenderer.default.copy {
                set(KaRenderingOption.TypeApproximation, KaTypeApproximation.TO_DENOTABLE_SUPERTYPE)
            }

            assertEquals("Number", approximatingRenderer.renderToString(capturedType))
            assertEquals("Any", approximatingRenderer.renderToString(intersectionType))
        }
    }

    @Test
    fun customPieceRenderer(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                push(KaPiece.FunctionBody) { output.append(" { compiled code }", KaTextAttribute.Comment) }
            }

            assertEquals(
                "fun withBody(): Int { compiled code }",
                renderer.renderToString(mainFile.declaration("withBody").symbol),
            )

            val classNameRenderer = KaRenderer.default.copy {
                push(KaPiece.ClassName) { classId -> output.append(classId.asFqNameString(), KaTextAttribute.Identifier) }
            }

            assertEquals(
                """
                @kotlin.Deprecated(message = "out")
                fun annotated()
                """.trimIndent(),
                classNameRenderer.renderToString(mainFile.declaration("annotated").symbol),
            )
        }
    }

    /** A renderer which orders class members alphabetically by their rendered text, for deterministic member-list assertions. */
    private fun alphabeticallyOrderingRenderer(customizations: KaRendererBuilder.() -> Unit): KaRenderer =
        KaRenderer.default.copy {
            set(KaRenderingOption.ClassMemberOrdering) { first, second ->
                KaRenderer.default.renderToString(first).compareTo(KaRenderer.default.renderToString(second))
            }
            customizations()
        }

    @Test
    fun nestedPieceDetection(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                push(object : KaPieceRenderer<KaType>(KaPiece.Type) {
                    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
                    override fun render(value: KaType, next: () -> Unit): Boolean {
                        // A type is only nested when requested by another type, so the outermost type alone gets the marker.
                        if (!context.isInside(KaPiece.Type)) {
                            output.append("/* top */ ", KaTextAttribute.Comment)
                        }
                        return false
                    }
                })
            }

            assertEquals(
                "fun provide(): /* top */ List<String>",
                renderer.renderToString(mainFile.declaration("provide").symbol),
            )
        }
    }

    @Test
    fun nextDelegation(mainFile: KtFile) {
        analyze(mainFile) {
            fun KaRendererBuilder.pushWrappingRenderer(prefix: String, suffix: String) {
                push(object : KaPieceRenderer<KaNamedSymbol>(KaPiece.SymbolName) {
                    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
                    override fun render(value: KaNamedSymbol, next: () -> Unit): Boolean {
                        output.append(prefix, KaTextAttribute.Punctuation)
                        next()
                        output.append(suffix, KaTextAttribute.Punctuation)
                        return true
                    }
                })
            }

            val renderer = KaRenderer.default.copy {
                pushWrappingRenderer("[", "]")
                pushWrappingRenderer("<", ">")
            }

            assertEquals(
                "fun <[greet]>(): Int",
                renderer.renderToString(mainFile.declaration("greet").symbol),
            )
        }
    }

    @Test
    fun nextDoubleRendering(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                push(object : KaPieceRenderer<KaNamedSymbol>(KaPiece.SymbolName) {
                    context(session: KaSession, context: KaRenderingContext, output: KaRenderingOutput)
                    override fun render(value: KaNamedSymbol, next: () -> Unit): Boolean {
                        // Returning `false` after calling `next` is a misuse: the engine falls back to the renderer beneath even
                        // though `next` has already invoked it, so the name is rendered twice.
                        next()
                        return false
                    }
                })
            }

            assertEquals(
                "fun greetgreet(): Int",
                renderer.renderToString(mainFile.declaration("greet").symbol),
            )
        }
    }

    @Test
    fun constantLiterals(mainFile: KtFile) {
        analyze(mainFile) {
            fun renderConstant(name: String): String {
                val property = mainFile.declaration(name).symbol as KaKotlinPropertySymbol
                val constant = (property.initializer as KaConstantInitializerValue).constant

                val output = KaRenderingOutput.plainString()
                KaRenderer.default.render(constant, KaPiece.ConstantValue, output)
                return output.toString()
            }

            assertEquals($$"\"quote:\\\" backslash:\\\\ dollar:\\$template newline:\\n tab:\\t\"", renderConstant("STRING"))
            assertEquals("'\\''", renderConstant("CHAR_QUOTE"))
            assertEquals("'\\\\'", renderConstant("CHAR_BACKSLASH"))
            assertEquals("'\\n'", renderConstant("CHAR_NEWLINE"))
            assertEquals("'\\$'", renderConstant("CHAR_DOLLAR"))
            assertEquals("'@'", renderConstant("CHAR_LETTER"))
        }
    }

    @Test
    fun pieceWithoutRenderer(mainFile: KtFile) {
        analyze(mainFile) {
            val fooClass = mainFile.declarations.single() as KtClass
            val fooSymbol = fooClass.symbol

            val customPiece = KaPiece.create<KaDeclarationSymbol>()

            class CustomPieceNotFoundException : RuntimeException()

            val renderer = KaRenderer.default.copy {
                push(KaPiece.Unknown) { [value, piece] ->
                    assertEquals(fooSymbol, value)
                    assertEquals(customPiece, piece)
                    throw CustomPieceNotFoundException()
                }
            }

            assertThrows<CustomPieceNotFoundException> {
                val output = KaRenderingOutput.plainString()
                renderer.render(fooSymbol, customPiece, output)
            }
        }
    }

    @Test
    fun definitelyNotNullTypeLinks(mainFile: KtFile) {
        analyze(mainFile) {
            val returnType = (mainFile.declaration("elvisLike").symbol as KaNamedFunctionSymbol).returnType

            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.LinkSymbols, true)
            }

            assertEquals("T{T} & Any{kotlin.Any}", renderer.renderWithLinks(returnType, KaPiece.Type))

            val qualifyingRenderer = renderer.copy {
                set(KaRenderingOption.ClassTypeQualification, KaClassTypeQualification.FULLY_QUALIFIED)
            }

            assertEquals("T{T} & kotlin{kotlin}.Any{kotlin.Any}", qualifyingRenderer.renderWithLinks(returnType, KaPiece.Type))
        }
    }

    @Test
    @Suppress("DEPRECATION")
    fun packageRendering(mainFile: KtFile) {
        analyze(mainFile) {
            val kaPackage = findPackage(FqName("foo.bar"))!!
            assertEquals("package foo.bar", KaRenderer.default.renderWithLinks(kaPackage, KaPiece.Package))

            val linkingRenderer = KaRenderer.default.copy {
                set(KaRenderingOption.LinkSymbols, true)
            }

            assertEquals("package foo{foo}.bar{foo.bar}", linkingRenderer.renderWithLinks(kaPackage, KaPiece.Package))

            val namespaceRenderer = KaRenderer.default.copy {
                push(KaPiece.Package) { value -> output.append("namespace ${value.fqName}", KaTextAttribute.Identifier) }
            }

            assertEquals("namespace foo.bar", namespaceRenderer.renderWithLinks(kaPackage, KaPiece.Package))
            assertEquals("namespace foo.bar", namespaceRenderer.renderToString(findPackageSymbol(FqName("foo.bar"))!!))
        }
    }

    @Test
    fun annotationEnumEntryLinks(mainFile: KtFile) {
        analyze(mainFile) {
            val renderer = KaRenderer.default.copy {
                set(KaRenderingOption.LinkSymbols, true)
            }

            fun renderAnnotationWithLinks(className: String): String {
                val annotation = mainFile.declaration(className).symbol.annotations.single()
                return renderer.renderWithLinks(annotation to null, KaPiece.Annotation)
            }

            assertEquals("@Tag{Tag}(choice = Choice{Choice}.`when`{Choice.when})", renderAnnotationWithLinks("Escaped"))
            assertEquals("@Tag{Tag}(choice = Choice{Choice}.PLAIN{Choice.PLAIN})", renderAnnotationWithLinks("Plain"))
            assertEquals("@JavaTag{JavaTag}(choice = JavaChoice{JavaChoice}.`in`{JavaChoice.in})", renderAnnotationWithLinks("Java"))

            // The entry is resolved only to link it, so the plain text output is the same without the links.
            assertEquals(
                """
                @Tag(choice = Choice.`when`)
                class Escaped
                """.trimIndent(),
                KaRenderer.default.renderToString(mainFile.declaration("Escaped").symbol),
            )
        }
    }

    @Test
    fun supertypeConstructorCalls(mainFile: KtFile) {
        analyze(mainFile) {
            val anonymousObject = PsiTreeUtil.findChildOfType(mainFile, KtObjectLiteralExpression::class.java)!!.objectDeclaration
            assertEquals("object : Base(), Interface", KaRenderer.default.renderToString(anonymousObject.symbol))

            val localClass = PsiTreeUtil.findChildrenOfType(mainFile, KtClass::class.java).single { it.name == "LocalSecondaryOnly" }
            assertEquals(
                """
                class LocalSecondaryOnly : Base {
                    constructor()
                }
                """.trimIndent(),
                KaRenderer.default.renderToString(localClass.symbol),
            )

            // A supertype which is rendered on its own comes with its class, so it is rendered as in the class header.
            val secondaryOnlyClass = mainFile.declaration("SecondaryOnly").symbol as KaClassSymbol
            val output = KaRenderingOutput.plainString()
            KaRenderer.default.render(secondaryOnlyClass.superTypes.single() to secondaryOnlyClass, KaPiece.Supertype, output)
            assertEquals("Base", output.toString())
        }
    }

    private fun KtFile.declaration(name: String): KtDeclaration =
        declarations.single { it.name == name }
}

context(_: KaSession)
private fun <T> KaRenderer.renderWithLinks(value: T, piece: KaPiece<T>): String {
    val output = LinkRenderingOutput()
    render(value, piece, output)
    return output.toString()
}

private class LinkRenderingOutput : KaRenderingOutput {
    private val delegate = KaRenderingOutput.plainString()

    override fun append(text: String, attributes: Set<KaTextAttribute>): KaRenderingOutput = apply {
        delegate.append(text, attributes)
        for (attribute in attributes) {
            if (attribute is KaTextAttribute.Symbol) {
                delegate.append("{${linkTarget(attribute.symbol)}}", KaTextAttribute.Comment)
            }
            if (attribute is KaTextAttribute.Package) {
                delegate.append("{${attribute.kaPackage.fqName.asString()}}", KaTextAttribute.Comment)
            }
        }
    }

    override fun space(): KaRenderingOutput = apply { delegate.space() }
    override fun pushIndent(): KaRenderingOutput = apply { delegate.pushIndent() }
    override fun popIndent(): KaRenderingOutput = apply { delegate.popIndent() }
    override fun newLine(): KaRenderingOutput = apply { delegate.newLine() }
    override fun toString(): String = delegate.toString()

    private fun linkTarget(symbol: KaSymbol): String {
        val target = when (symbol) {
            is KaClassLikeSymbol -> symbol.classId?.asFqNameString()
            is KaCallableSymbol -> symbol.callableId?.asSingleFqName()?.asString()
            is KaNamedSymbol -> symbol.name.asString()
            else -> null
        }

        return target ?: error("Unexpected link target: $symbol")
    }
}
