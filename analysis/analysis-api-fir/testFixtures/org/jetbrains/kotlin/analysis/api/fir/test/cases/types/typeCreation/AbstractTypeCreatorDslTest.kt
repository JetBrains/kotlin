/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.types.typeCreation

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.base.KaContextReceiver
import org.jetbrains.kotlin.analysis.api.expressions.expressionType
import org.jetbrains.kotlin.analysis.api.renderer.render
import org.jetbrains.kotlin.analysis.api.renderer.types.impl.KaTypeRendererForSource
import org.jetbrains.kotlin.analysis.api.renderer.types.renderers.KaCapturedTypeRenderer
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaDebugRenderer
import org.jetbrains.kotlin.analysis.api.symbols.KaTypeParameterSymbol
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.analysis.api.types.typeCreation.KaTypeCreator
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiBasedTest
import org.jetbrains.kotlin.analysis.test.framework.projectStructure.KtTestModule
import org.jetbrains.kotlin.analysis.test.framework.services.expressionMarkerProvider
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.moduleStructure
import org.jetbrains.kotlin.test.services.testInfo
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.util.capitalizeDecapitalize.capitalizeAsciiOnly
import org.jetbrains.kotlin.util.capitalizeDecapitalize.decapitalizeAsciiOnly
import java.lang.reflect.InvocationTargetException
import kotlin.reflect.KClass
import kotlin.reflect.KFunction
import kotlin.reflect.full.primaryConstructor

/**
 * Test for type building DSL from [org.jetbrains.kotlin.analysis.api.types.typeCreation.KaTypeCreator].
 *
 * The test reuses the regular test infrastructure to retrieve types from expressions in the test data.
 * The test builds a `caret -> type` mapping from the test data and then runs a corresponding DSL test from
 * [DslTypeCreationTestCases]. Each `caret` in the test file should mark a `KtExpression`, return type of which should be used
 * in the type construction.
 *
 * If the test file is named `A.kt` and is placed inside `analysis/analysis-api/testData/types/typeCreation/byDsl/classType`,
 * then there should be a function called `testA` in the `ClassTypeCreatorDslTestCases` subclass of [DslTypeCreationTestCases],
 * which retrieves types from [DslTypeCreationTestCases.caretToType] mapping and returns some value constructed from them using
 * the type-building DSL. The returned value is then rendered in the output file `A.txt`. The mapping from directories (`/classType`) to the
 * corresponding test cases (`ClassTypeCreatorDslTestCases`) is located in [TypeCreatorDslTestRenderer.testClassesMapping].
 *
 * If the test case throws an exception, the exception is rendered instead of the value.
 *
 * With the [TypeCreatorDslTestRenderer.Directives.RENDER_PRETTY_ONLY] directive, only the pretty-rendered value is printed,
 * without the full dump of its properties.
 */
abstract class AbstractTypeCreatorDslTest : AbstractAnalysisApiBasedTest() {
    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(TypeCreatorDslTestRenderer.Directives)

    override fun doTestByMainFile(mainFile: KtFile, mainModule: KtTestModule, testServices: TestServices) {
        val actualText = analyzeForTest(mainFile) {
            val testInfo = testServices.testInfo
            assert(testInfo.methodName.startsWith("test"))

            TypeCreatorDslTestRenderer.createdTypePresentation(
                mainFile,
                testServices,
                directoryName = testInfo.className.substringAfterLast("$").decapitalizeAsciiOnly(),
                testDataFileName = testInfo.methodName.removePrefix("test").decapitalizeAsciiOnly()
            )
        }

        testServices.assertions.assertEqualsToTestOutputFile(actualText)
    }
}

object TypeCreatorDslTestRenderer {
    object Directives : SimpleDirectivesContainer() {
        val RENDER_PRETTY_ONLY by directive(
            "Render only the pretty-printed value without the full dump of its properties, e.g., for very large types"
        )
    }

    context(_: KaSession)
    fun createdTypePresentation(
        mainFile: KtFile,
        testServices: TestServices,
        directoryName: String,
        testDataFileName: String,
        processor: (Any?) -> Any? = { it }
    ): String {
        val caretToType = testServices.expressionMarkerProvider.getAllCarets(mainFile).associate { caret ->
            val qualifier = caret.qualifier
            val expressionType = testServices.expressionMarkerProvider.getBottommostElementOfTypeAtCaret<KtExpression>(
                mainFile,
                qualifier
            ).expressionType ?: error("Unable to retrieve type from `${caret.qualifier}` caret")

            qualifier to expressionType
        }

        val value = produceValue(directoryName, testDataFileName, caretToType).let(processor)
        val prettyOnly = Directives.RENDER_PRETTY_ONLY in testServices.moduleStructure.allDirectives
        return render(value, prettyOnly)
    }

    context(session: KaSession)
    private fun render(value: Any?, prettyOnly: Boolean): String {
        val renderer = KaTypeRendererForSource.WITH_QUALIFIED_NAMES.with {
            this.capturedTypeRenderer = KaCapturedTypeRenderer.AS_CAPTURED_TYPE_WITH_PROJECTION
        }

        fun debug(type: KaType): String = KaDebugRenderer(renderTypeByProperties = true).renderType(type)

        return buildString {
            fun appendDebugPart(vararg lines: String) {
                if (prettyOnly) return
                lines.forEach(::appendLine)
                appendLine()
            }

            when (value) {
                is KaType -> {
                    appendLine("KaType")
                    appendDebugPart(debug(value))
                    appendLine("Rendered type:")
                    appendLine(value.render(renderer, position = Variance.INVARIANT))
                }
                is KaTypeArgumentWithVariance -> {
                    appendLine("KaTypeArgumentWithVariance")
                    appendDebugPart("Variance: ${value.variance.name}", "Type: ${debug(value.type)}")
                    appendLine("Rendered type argument:")
                    appendLine("${value.variance.name} ${value.type.render(renderer, position = Variance.INVARIANT)}")
                }
                is KaContextReceiver -> {
                    appendLine("KaContextReceiver")
                    appendDebugPart("Label: ${value.label}", "Type: ${debug(value.type)}")
                    appendLine("Rendered context receiver:")
                    appendLine("${value.label}: ${value.type.render(renderer, position = Variance.INVARIANT)}")
                }
                is KaFunctionValueParameter -> {
                    appendLine("KaFunctionValueParameter")
                    appendDebugPart("Name: ${value.name}", "Type: ${debug(value.type)}")
                    appendLine("Rendered function value parameter:")
                    appendLine("${value.name}: ${value.type.render(renderer, position = Variance.INVARIANT)}")
                }
                is KaStarTypeProjection -> {
                    appendLine("KaStarTypeProjection")
                }
                is Throwable -> {
                    appendLine("Exception")
                    appendLine("${value::class.simpleName}: ${value.message}")
                }
                null -> {
                    appendLine("null")
                }
                else -> error("Unable to render ${value::class}")
            }
        }
    }

    context(session: KaSession)
    private fun produceValue(directoryName: String, testDataFileName: String, caretToType: Map<String, KaType>): Any? {
        val testClass = testClassesMapping.getOrElse(directoryName) {
            error("Unable to find test class for $directoryName/$testDataFileName")
        }

        val testClassInstance = testClass.primaryConstructor?.call(session, caretToType)
            ?: error("Cannot construct test class for $directoryName")

        val testMethodName = "test" + testDataFileName.capitalizeAsciiOnly()

        val testMethod = testClass.members.filterIsInstance<KFunction<*>>()
            .single { it.name == testMethodName }

        return try {
            testMethod.call(testClassInstance)
        } catch (e: InvocationTargetException) {
            e.cause
        }
    }

    private val testClassesMapping: Map<String, KClass<out DslTypeCreationTestCases>> = mapOf(
        "classType" to ClassTypeCreatorDslTestCases::class,
        "dynamicType" to DynamicTypeCreatorDslTestCases::class,
        "starTypeProjection" to StarTypeProjectionCreatorDslTestCases::class,
        "varargArrayType" to VarargArrayTypeCreatorDslTestCases::class,
        "typeParameterType" to TypeParameterTypeCreatorDslTestCases::class,
        "typeProjection" to TypeProjectionCreatorDslTestCases::class,
        "capturedType" to CapturedTypeCreatorDslTestCases::class,
        "arrayType" to ArrayTypeCreatorDslTestCases::class,
        "flexibleType" to FlexibleTypeProjectionCreatorDslTestCases::class,
        "definitelyNotNullType" to DefinitelyNotNullTypeCreatorDslTestCases::class,
        "intersectionType" to IntersectionTypeCreatorDslTestCases::class,
        "unionType" to UnionTypeCreatorDslTestCases::class,
        "functionType" to FunctionTypeCreatorDslTestCases::class,
    )
}

sealed class DslTypeCreationTestCases(protected val session: KaSession, private val caretToType: Map<String, KaType>) {
    protected val typeCreator: KaTypeCreator
        get() = context(session) { org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator }

    protected val builtinTypes: KaBuiltinTypes
        get() = context(session) { org.jetbrains.kotlin.analysis.api.types.builtinTypes }

    protected fun getTypeByCaret(label: String): KaType {
        return caretToType[label]?.abbreviationOrSelf ?: error("No type for `$label`")
    }

    protected fun getClassLikeSymbolByCaret(label: String): KaClassLikeSymbol {
        return caretToType[label]?.abbreviationOrSelf?.symbol ?: error("No symbol for `$label`")
    }

    protected fun getTypeParameterSymbolByCaret(label: String): KaTypeParameterSymbol {
        return (caretToType[label] as? KaTypeParameterType)?.symbol ?: error("Type under `$label` is not a type parameter type")
    }
}

/**
 * Annotations that the compiler maps to dedicated type attributes, together with redundant ones: a custom annotation `MyAnno`,
 * a duplicate, an annotation requiring arguments, and `@ExtensionFunctionType`, which is only applicable to function types.
 *
 * `@Positive` is a type attribute annotation from the FIR test compiler plugin, so the test data should contain
 * the `WITH_FIR_TEST_COMPILER_PLUGIN` directive and declare `MyAnno`.
 */
internal val ATTRIBUTE_ANNOTATION_CLASS_IDS: List<ClassId> = listOf(
    "MyAnno",
    "kotlin/ExtensionFunctionType",
    "kotlin/UnsafeVariance",
    "kotlin/UnsafeVariance",
    "kotlin/internal/NoInfer",
    "kotlin/internal/Exact",
    "kotlin/jvm/internal/EnhancedNullability",
    "kotlin/ParameterName",
    "org/jetbrains/kotlin/plugin/sandbox/Positive",
).map(ClassId::fromString)
