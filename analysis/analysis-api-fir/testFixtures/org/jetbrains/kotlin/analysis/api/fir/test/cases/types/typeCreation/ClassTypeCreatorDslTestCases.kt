/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.types.typeCreation

import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.getExpectsForActual
import org.jetbrains.kotlin.analysis.api.types.KaClassErrorType
import org.jetbrains.kotlin.analysis.api.types.KaType
import org.jetbrains.kotlin.analysis.api.types.KaUsualClassType
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.Variance

@Suppress("UNUSED")
class ClassTypeCreatorDslTestCases(session: KaSession, caretToType: Map<String, KaType>) :
    DslTypeCreationTestCases(session, caretToType) {
    fun testIntTypeMarkNullable(): KaType {
        val intTypeSymbol = getClassLikeSymbolByCaret("int")
        return typeCreator.classType(intTypeSymbol) {
            isMarkedNullable = true
        }
    }

    fun testUserType(): KaType {
        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol)
    }

    fun testLocalUserType(): KaType {
        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol)
    }

    /**
     * The anonymous object captures `T` from `box`, so its type at the call site is `<anonymous><String>`.
     * The type is not created by the DSL, but taken as is, as it is the source of the copy tests.
     */
    fun testAnonymousObjectFromGenericFunction(): KaType {
        return getTypeByCaret("type")
    }

    fun testBoxedArrayWithStringTypeArgument(): KaType {
        val arrayTypeSymbol = getClassLikeSymbolByCaret("array")
        val stringType = getTypeByCaret("string")
        return typeCreator.classType(arrayTypeSymbol) {
            typeArgument(Variance.IN_VARIANCE) {
                stringType
            }
        }
    }

    fun testMoreTypeArgumentsThanExpected(): KaType {
        val arrayTypeSymbol = getClassLikeSymbolByCaret("array")
        val stringType = getTypeByCaret("string")
        return typeCreator.classType(arrayTypeSymbol) {
            typeArgument(Variance.IN_VARIANCE) {
                stringType
            }
            typeArgument(Variance.OUT_VARIANCE) {
                stringType
            }
            invariantTypeArgument(stringType)
        }
    }

    fun testLessTypeArgumentsThanExpected(): KaType {
        val arrayTypeSymbol = getClassLikeSymbolByCaret("array")
        return typeCreator.classType(arrayTypeSymbol)
    }

    fun testNonExistingClassId(): KaType {
        return typeCreator.classType(ClassId(FqName.ROOT, Name.identifier("MyClass"))) {
            isMarkedNullable = true
            annotation(ClassId.fromString("Anno"))
            invariantTypeArgument(builtinTypes.int)
            outerClasses { index, symbol ->
                invariantTypeArgument(builtinTypes.string)
            }
        }
    }

    fun testUserGenericTypeWithStarProjection(): KaType {
        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol) {
            typeArgument(starTypeProjection())
        }
    }

    fun testReassignedTypeArguments(): KaType {
        val stringType = getTypeByCaret("string")
        val intType = getTypeByCaret("int")
        return typeCreator.classType(StandardClassIds.List) {
            invariantTypeArgument(stringType)
            typeArguments = listOf(typeProjection(Variance.INVARIANT, intType))
        }
    }

    fun testReassignedAnnotations(): KaType {
        val annotationClassId1 = ClassId.fromString("MyAnno1")
        val annotationClassId2 = ClassId.fromString("MyAnno2")

        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol) {
            annotation(annotationClassId1)
            annotations = listOf(annotationClassId2)
        }
    }

    fun testNonExistingClassIdWithAnnotations(): KaType {
        val annotationClassId1 = ClassId.fromString("MyAnno1")
        val annotationClassId2 = ClassId.fromString("MyAnno2")
        val annotationClassId3 = ClassId.fromString("MyAnno3")

        return typeCreator.classType(ClassId(FqName.ROOT, Name.identifier("MyClass"))) {
            annotation(annotationClassId1)
            annotation(annotationClassId2)
            annotation(annotationClassId3)
        }
    }

    fun testUserTypeWithAnnotations(): KaType {
        val annotationClassId1 = ClassId.fromString("MyAnno1")
        val annotationClassId2 = ClassId.fromString("MyAnno2")
        val annotationClassId3 = ClassId.fromString("MyAnno3")

        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol) {
            annotation(annotationClassId1)
            annotation(annotationClassId2)
            annotation(annotationClassId3)
        }
    }

    fun testWithAnnotationRequiringArguments(): KaType {
        val annotationClassId = ClassId.fromString("MyAnno")

        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol) {
            annotation(annotationClassId)
        }
    }

    fun testWithGenericAnnotation(): KaType {
        val annotationClassId = ClassId.fromString("MyAnno")

        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol) {
            annotation(annotationClassId)
        }
    }

    fun testUserTypeWithAttributeAnnotations(): KaType {
        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol) {
            annotations(ATTRIBUTE_ANNOTATION_CLASS_IDS)
        }
    }

    fun testFunctionClassWithAttributeAnnotations(): KaType {
        val stringType = getTypeByCaret("string")
        val intType = getTypeByCaret("int")
        return typeCreator.classType(StandardClassIds.FunctionN(1)) {
            invariantTypeArgument(stringType)
            invariantTypeArgument(intType)
            annotations(ATTRIBUTE_ANNOTATION_CLASS_IDS)
        }
    }

    fun testFunctionTypeAliasWithAttributeAnnotations(): KaType {
        val alias = getClassLikeSymbolByCaret("alias")
        return typeCreator.classType(alias) {
            annotations(ATTRIBUTE_ANNOTATION_CLASS_IDS)
        }
    }

    fun testUserTypeWithPositiveAnnotation(): KaType {
        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol) {
            annotation(ClassId.fromString("org/jetbrains/kotlin/plugin/sandbox/Positive"))
        }
    }

    fun testUserTypeWithNegativeAnnotation(): KaType {
        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol) {
            annotation(ClassId.fromString("org/jetbrains/kotlin/plugin/sandbox/Negative"))
        }
    }

    fun testUserTypeWithPositiveAndNegativeAnnotations(): KaType {
        val userTypeSymbol = getClassLikeSymbolByCaret("type")
        return typeCreator.classType(userTypeSymbol) {
            annotation(ClassId.fromString("org/jetbrains/kotlin/plugin/sandbox/Positive"))
            annotation(ClassId.fromString("org/jetbrains/kotlin/plugin/sandbox/Negative"))
        }
    }

    fun testGenericTypeAliasWithIntArgument(): KaType {
        val alias = getClassLikeSymbolByCaret("alias")
        val argument = getTypeByCaret("argument")

        return typeCreator.classType(alias) {
            invariantTypeArgument(argument)
        }
    }

    fun testGenericTypeAliasWithNoArguments(): KaType {
        val alias = getClassLikeSymbolByCaret("alias")

        return typeCreator.classType(alias)
    }

    fun testTypeAlias(): KaType {
        val alias = getClassLikeSymbolByCaret("alias")

        return typeCreator.classType(alias)
    }

    fun testTypeAliasWithNestedTypeAliases(): KaType {
        val alias = getClassLikeSymbolByCaret("alias")

        return typeCreator.classType(alias)
    }

    fun testListWithTypeAliasArgument(): KaType {
        val alias = getTypeByCaret("alias")
        return typeCreator.classType(StandardClassIds.List) {
            invariantTypeArgument(alias)
        }
    }

    fun testInnerClassWithOuterTypeArguments(): KaType {
        val innerTypeSymbol = getClassLikeSymbolByCaret("type")

        return typeCreator.classType(innerTypeSymbol) {
            invariantTypeArgument(getTypeByCaret("long"))
            invariantTypeArgument(getTypeByCaret("double"))

            outerClasses { index, symbol ->
                when (symbol.name?.asString()) {
                    "Middle" -> {
                        invariantTypeArgument(getTypeByCaret("boolean"))
                        invariantTypeArgument(getTypeByCaret("char"))
                    }
                }
            }

            // `outerClasses` is intentionally called twice: every call visits all outer qualifiers again,
            // and the type arguments registered in it are added to the ones from the previous calls.
            // `Middle` is nested in `Outer`, not inner, so the type argument of `Outer` is ignored.
            outerClasses { index, symbol ->
                when (symbol.name?.asString()) {
                    "Outer" -> invariantTypeArgument(getTypeByCaret("long"))
                }
            }
        }
    }

    fun testMissingDependencyCandidateSymbol(): KaType {
        val errorType = getTypeByCaret("type") as KaClassErrorType
        val symbol = errorType.candidateSymbols.single()
        return typeCreator.classType(symbol) {
            isMarkedNullable = true
            annotation(ClassId.fromString("main/Anno"))
            invariantTypeArgument(builtinTypes.int)
            outerClasses { index, symbol ->
                invariantTypeArgument(builtinTypes.string)
            }
        }
    }

    /**
     * The candidate symbol is `base.Foo` from the `base` module, which has no type parameters.
     * Its class ID resolves to a different `base.Foo<T>` from the use-site module, which has one type parameter.
     */
    fun testMissingDependencyCandidateSymbolWithClashingUseSiteClass(): KaType {
        val errorType = getTypeByCaret("type") as KaClassErrorType
        val symbol = errorType.candidateSymbols.single()
        return typeCreator.classType(symbol)
    }

    /**
     * The symbol under the caret is the `actual` class `Foo` from the platform module, and its `expect` class comes from the common
     * module. The class ID of the `expect` class resolves to the `actual` class from the use-site module.
     */
    fun testExpectClassSymbolFromPlatformModule(): KaType {
        val actualSymbol = getClassLikeSymbolByCaret("type")
        check(typeCreator.classType(actualSymbol) is KaUsualClassType) { "The `actual` class should produce a regular class type" }

        val expectSymbol = context(session) { actualSymbol.getExpectsForActual() }.single() as KaClassLikeSymbol
        return typeCreator.classType(expectSymbol) {
            invariantTypeArgument(builtinTypes.int)
        }
    }

    fun testInnerClassOfGenericClass(): KaType {
        val innerTypeSymbol = getClassLikeSymbolByCaret("type")

        return typeCreator.classType(innerTypeSymbol) {
            invariantTypeArgument(getTypeByCaret("string"))
            outerClasses { index, _ ->
                check(index == 0)
                invariantTypeArgument(getTypeByCaret("int"))
            }
        }.checkSameAsTypeAtCaret()
    }

    fun testMixedInnerAndNestedClasses(): KaType {
        val innerTypeSymbol = getClassLikeSymbolByCaret("type")

        return typeCreator.classType(innerTypeSymbol) {
            invariantTypeArgument(getTypeByCaret("string"))
            outerClasses { index, symbol ->
                when (index) {
                    // `Outer` is nested, so the type arguments of `Top` are ignored
                    0 -> invariantTypeArgument(getTypeByCaret("string"))
                    1 -> invariantTypeArgument(getTypeByCaret("int"))
                    // `Middle` has no type parameters
                    2 -> invariantTypeArgument(getTypeByCaret("string"))
                    else -> error("Unexpected outer class $symbol at $index")
                }
            }
        }.checkSameAsTypeAtCaret()
    }

    fun testInnerClassOfLocalClass(): KaType {
        val innerTypeSymbol = getClassLikeSymbolByCaret("type")

        return typeCreator.classType(innerTypeSymbol) {
            invariantTypeArgument(getTypeByCaret("string"))
            // The type parameter `F` captured from the containing function is used as its own argument
            outerClasses { index, _ ->
                check(index == 0)
                invariantTypeArgument(getTypeByCaret("int"))
            }
        }.checkSameAsTypeAtCaret()
    }

    fun testInnerClassOfLocalClassNoArgs(): KaType {
        val innerTypeSymbol = getClassLikeSymbolByCaret("type")

        return typeCreator.classType(innerTypeSymbol)
    }

    fun testInnerClassOfLocalClassInGenericMember(): KaType {
        val innerTypeSymbol = getClassLikeSymbolByCaret("type")

        return typeCreator.classType(innerTypeSymbol) {
            invariantTypeArgument(getTypeByCaret("string"))
            // The qualifiers stop at the local class, so `A` is not visited.
            // The type parameters `F` and `AA` captured from the containing declarations are used as their own arguments
            outerClasses { index, symbol ->
                check(index == 0 && symbol.name?.asString() == "Local") { "Unexpected outer class $symbol at $index" }
                invariantTypeArgument(getTypeByCaret("int"))
            }
        }.checkSameAsTypeAtCaret()
    }

    fun testNestedClassOfGenericClass(): KaType {
        val nestedTypeSymbol = getClassLikeSymbolByCaret("type")

        return typeCreator.classType(nestedTypeSymbol) {
            invariantTypeArgument(getTypeByCaret("string"))
            // `Nested` is not inner, so the type arguments of `Outer` are ignored
            outerClasses { _, _ -> invariantTypeArgument(getTypeByCaret("string")) }
        }.checkSameAsTypeAtCaret()
    }

    fun testCompanionOfGenericClass(): KaType {
        val companionTypeSymbol = getClassLikeSymbolByCaret("type")

        return typeCreator.classType(companionTypeSymbol) {
            repeat(10) {
                invariantTypeArgument(arrayType(dynamicType()))
            }

            outerClasses { _, _ ->
                repeat(10) {
                    invariantTypeArgument(dynamicType())
                }
            }
        }
    }

    fun testCompanionOfGenericClassNoArgs(): KaType {
        val companionTypeSymbol = getClassLikeSymbolByCaret("type")

        return typeCreator.classType(companionTypeSymbol)
    }

    /**
     * Checks that the created type is exactly the type at the `type` caret, including the synthetic type arguments of local types.
     *
     * All local classes capture the type parameters of their outer declarations, i.e., of generic functions and classes.
     * A type of a local class has a synthetic type argument for each captured type parameter, which is not shown by the
     * [qualifiers][org.jetbrains.kotlin.analysis.api.types.KaClassType.qualifiers] of the type.
     * As the test data only renders the qualifiers, it cannot catch wrong synthetic type arguments, so this check is needed.
     *
     * For example:
     *
     * ```kotlin
     * class A<AA> {
     *     fun <F> foo() {
     *         class Local<L> {
     *             inner class Inner<I>
     *         }
     *
     *         val x: Local<Int>.Inner<String> = Local<Int>().Inner<String>()
     *     }
     * }
     * ```
     *
     * The type of `x` has the type arguments `[String, Int, F, AA]`, where `F` and `AA` are synthetic.
     */
    private fun KaType.checkSameAsTypeAtCaret(): KaType = apply {
        val expectedType = getTypeByCaret("type")
        check(this == expectedType) { "The created type `$this` differs from the type at the caret `$expectedType`" }
    }
}
