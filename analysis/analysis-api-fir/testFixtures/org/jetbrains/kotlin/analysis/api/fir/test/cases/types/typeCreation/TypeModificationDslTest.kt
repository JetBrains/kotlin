/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.analysis.api.fir.test.cases.types.typeCreation

import com.intellij.testFramework.TestDataPath
import org.jetbrains.kotlin.analysis.api.KaSession
import org.jetbrains.kotlin.analysis.api.scopes.scope
import org.jetbrains.kotlin.analysis.api.types.*
import org.jetbrains.kotlin.analysis.api.types.typeCreation.copy
import org.jetbrains.kotlin.analysis.api.types.typeCreation.typeCreator
import org.jetbrains.kotlin.analysis.test.framework.base.AbstractAnalysisApiExecutionTest
import org.jetbrains.kotlin.analysis.test.framework.base.AnalysisApiExecutionTestEnvironment
import org.jetbrains.kotlin.analysis.test.framework.base.AnalysisApiTestEnvironmentStorage
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.test.directives.model.DirectivesContainer
import org.jetbrains.kotlin.test.services.assertions
import org.jetbrains.kotlin.test.services.testInfo
import org.jetbrains.kotlin.types.Variance
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import kotlin.test.fail

@TestMetadata("analysis/analysis-api/testData/types/typeCreation/byDsl")
@TestDataPath($$"$PROJECT_ROOT")
@Disabled("Only the concrete subclasses of 'AbstractTypeModificationDslTest' should run")
abstract class AbstractTypeModificationDslTest : AbstractTypeModificationDslTestBase("../analysis-api/testData/types/typeCreation/byDsl") {

    // region KaClassType modifications

    @Test
    @TestMetadata("classType/intTypeMarkNullable.kt")
    fun `classType intTypeMarkNullable +markNotNull`() = test<KaUsualClassType> { type ->
        type.copy {
            isMarkedNullable = false
        }
    }

    @Test
    @TestMetadata("classType/intTypeMarkNullable.kt")
    fun `classType intTypeMarkNullable +markNullableOnceAgain`() = test<KaClassType> { type ->
        type.copy {
            isMarkedNullable = true
        }
    }

    @Test
    @TestMetadata("classType/userType.kt")
    fun `classType userType +markNullable`() = test<KaClassType> { type ->
        type.copy {
            isMarkedNullable = true
        }
    }

    @Test
    @TestMetadata("classType/userType.kt")
    fun `classType userType +addAnnotation`() = test<KaUsualClassType> { type ->
        type.copy {
            annotation(ClassId.fromString("MyAnno"))
        }
    }

    @Test
    @TestMetadata("classType/userType.kt")
    fun `classType userType +addNonExistentAnnotation`() = test<KaUsualClassType> { type ->
        type.copy {
            annotation(ClassId.fromString("NonExistentAnno"))
        }
    }

    @Test
    @TestMetadata("classType/userType.kt")
    fun `classType userType +addAttributeAnnotations`() = test<KaUsualClassType> { type ->
        type.copy {
            annotations(ATTRIBUTE_ANNOTATION_CLASS_IDS)
        }
    }

    @Test
    @TestMetadata("classType/userTypeWithAnnotations.kt")
    fun `classType userTypeWithAnnotations +markNullable`() = test<KaClassType> { type ->
        type.copy {
            isMarkedNullable = true
        }
    }

    @Test
    @TestMetadata("classType/userTypeWithAnnotations.kt")
    fun `classType userTypeWithAnnotations +addAnnotation`() = test<KaClassType> { type ->
        type.copy {
            annotation(ClassId.fromString("MyAnno4"))
        }
    }

    @Test
    @TestMetadata("classType/boxedArrayWithStringTypeArgument.kt")
    fun `classType boxedArrayWithStringTypeArgument +markNullable`() = test<KaClassType> { type ->
        type.copy {
            isMarkedNullable = true
        }
    }

    @Test
    @TestMetadata("classType/boxedArrayWithStringTypeArgument.kt")
    fun `classType boxedArrayWithStringTypeArgument +addTypeArgument`() = test<KaClassType> { type ->
        type.copy {
            typeArgument(typeCreator.starTypeProjection())
        }
    }

    @Test
    @TestMetadata("classType/boxedArrayWithStringTypeArgument.kt")
    fun `classType boxedArrayWithStringTypeArgument +replaceTypeArgument`() = test<KaClassType> { type ->
        type.copy {
            typeArguments = listOf(typeCreator.typeProjection(Variance.INVARIANT, builtinTypes.int))
        }
    }

    @Test
    @TestMetadata("classType/boxedArrayWithStringTypeArgument.kt")
    fun `classType boxedArrayWithStringTypeArgument +clearTypeArguments`() = test<KaClassType> { type ->
        type.copy {
            typeArguments = emptyList()
        }
    }

    @Test
    @TestMetadata("classType/boxedArrayWithStringTypeArgument.kt")
    fun `classType boxedArrayWithStringTypeArgument +assignedCollectionIsCopied`() = test<KaClassType> { type ->
        type.copy {
            val arguments = mutableListOf<KaTypeProjection>(typeCreator.typeProjection(Variance.INVARIANT, builtinTypes.int))
            typeArguments = arguments

            // Should not affect the resulting type as the assigned collection is copied
            arguments.clear()
        }
    }

    @Test
    @TestMetadata("classType/boxedArrayWithStringTypeArgument.kt")
    fun `classType boxedArrayWithStringTypeArgument +selfReassignedTypeArguments`() = test<KaClassType> { type ->
        type.copy {
            typeArguments = typeArguments
        }
    }

    @Test
    @TestMetadata("classType/boxedArrayWithStringTypeArgument.kt")
    fun `classType boxedArrayWithStringTypeArgument +restoreSavedTypeArguments`() = test<KaClassType> { type ->
        type.copy {
            val savedTypeArguments = typeArguments
            typeArguments = emptyList()
            typeArguments = savedTypeArguments
        }
    }

    @Test
    @TestMetadata("classType/userTypeWithAnnotations.kt")
    fun `classType userTypeWithAnnotations +replaceAnnotations`() = test<KaClassType> { type ->
        type.copy {
            annotations = listOf(ClassId.fromString("MyAnno4"))
        }
    }

    @Test
    @TestMetadata("classType/userTypeWithAnnotations.kt")
    fun `classType userTypeWithAnnotations +clearAnnotations`() = test<KaClassType> { type ->
        type.copy {
            annotations = emptyList()
        }
    }

    @Test
    @TestMetadata("classType/userTypeWithAnnotations.kt")
    fun `classType userTypeWithAnnotations +reverseAnnotations`() = test<KaClassType> { type ->
        type.copy {
            annotations = annotations.asReversed()
        }
    }

    @Test
    @TestMetadata("classType/userTypeWithAnnotations.kt")
    fun `classType userTypeWithAnnotations +selfReassignedAnnotations`() = test<KaClassType> { type ->
        type.copy {
            annotations = annotations
        }
    }

    @Test
    @TestMetadata("classType/userTypeWithAnnotations.kt")
    fun `classType userTypeWithAnnotations +restoreSavedAnnotations`() = test<KaClassType> { type ->
        type.copy {
            val savedAnnotations = annotations
            annotations = emptyList()
            annotations = savedAnnotations
        }
    }

    @Test
    @TestMetadata("classType/typeAlias.kt")
    fun `classType typeAlias +markNullable`() = test<KaClassType> { type ->
        type.copy {
            isMarkedNullable = true
        }
    }

    @Test
    @TestMetadata("classType/typeAlias.kt")
    fun `classType typeAlias +addTypeAliasAnnotation`() = test<KaClassType> { type ->
        type.copy {
            annotation(ClassId.fromString("/MyAlias"))
        }
    }

    @Test
    @TestMetadata("classType/genericTypeAliasWithIntArgument.kt")
    fun `classType genericTypeAliasWithIntArgument +markNullable`() = test<KaUsualClassType> { type ->
        type.copy {
            isMarkedNullable = true
        }
    }

    /**
     * The argument of the type parameter captured by the anonymous object is not rendered, as it is not a part of the qualifiers.
     * So the type of the member `v` is rendered instead, which is the captured argument after the substitution.
     */
    @Test
    @TestMetadata("classType/anonymousObjectFromGenericFunction.kt")
    fun `classType anonymousObjectFromGenericFunction +markNullableMemberType`() = test<KaUsualClassType> { type ->
        fun KaType.memberType(): KaType {
            val memberScope = scope ?: error("No scope for `$this`")
            return memberScope.getCallableSignatures(Name.identifier("v")).single().returnType
        }

        val sourceMemberType = type.memberType()
        check((sourceMemberType as? KaClassType)?.classId == StandardClassIds.String) {
            "Unexpected type of `v` in the source type: `$sourceMemberType`"
        }

        type.markNullableCheckingRoundTrip().memberType()
    }

    @Test
    @TestMetadata("classType/innerClassWithOuterTypeArguments.kt")
    fun `classType innerClassWithOuterTypeArguments +markNullable`() = test<KaUsualClassType> { type ->
        type.markNullableCheckingRoundTrip()
    }

    @Test
    @TestMetadata("classType/innerClassOfGenericClass.kt")
    fun `classType innerClassOfGenericClass +markNullable`() = test<KaUsualClassType> { type ->
        type.markNullableCheckingRoundTrip()
    }

    @Test
    @TestMetadata("classType/mixedInnerAndNestedClasses.kt")
    fun `classType mixedInnerAndNestedClasses +markNullable`() = test<KaUsualClassType> { type ->
        type.markNullableCheckingRoundTrip()
    }

    @Test
    @TestMetadata("classType/innerClassOfLocalClass.kt")
    fun `classType innerClassOfLocalClass +markNullable`() = test<KaUsualClassType> { type ->
        type.markNullableCheckingRoundTrip()
    }

    @Test
    @TestMetadata("classType/innerClassOfLocalClassInGenericMember.kt")
    fun `classType innerClassOfLocalClassInGenericMember +markNullable`() = test<KaUsualClassType> { type ->
        type.markNullableCheckingRoundTrip()
    }

    @Test
    @TestMetadata("classType/nestedClassOfGenericClass.kt")
    fun `classType nestedClassOfGenericClass +markNullable`() = test<KaUsualClassType> { type ->
        type.markNullableCheckingRoundTrip()
    }

    @Test
    @TestMetadata("classType/companionOfGenericClass.kt")
    fun `classType companionOfGenericClass +markNullable`() = test<KaUsualClassType> { type ->
        type.markNullableCheckingRoundTrip()
    }

    @Test
    @TestMetadata("classType/innerClassWithOuterTypeArguments.kt")
    fun `classType innerClassWithOuterTypeArguments +reverseTypeArguments`() = test<KaUsualClassType> { type ->
        type.copy {
            typeArguments = typeArguments.asReversed()
            outerClasses { _, _ -> typeArguments = typeArguments.asReversed() }
        }
    }

    // endregion

    // region KaFunctionType modifications

    @Test
    @TestMetadata("functionType/basicFunWithIntReturnType.kt")
    fun `functionType basicFunWithIntReturnType +markNullable`() = test<KaFunctionType> { type ->
        type.copy {
            isMarkedNullable = true
        }
    }

    @Test
    @TestMetadata("functionType/basicFunWithIntReturnType.kt")
    fun `functionType basicFunWithIntReturnType +makeSuspend`() = test<KaFunctionType> { type ->
        type.copy {
            isSuspend = true
        }
    }

    @Test
    @TestMetadata("functionType/basicFunWithIntReturnType.kt")
    fun `functionType basicFunWithIntReturnType +makeReflect`() = test<KaFunctionType> { type ->
        type.copy {
            isReflectType = true
        }
    }

    @Test
    @TestMetadata("functionType/basicNullableFunWithUserReturnType.kt")
    fun `functionType basicNullableFunWithUserReturnType +markNotNull`() = test<KaFunctionType> { type ->
        type.copy {
            isMarkedNullable = false
        }
    }

    @Test
    @TestMetadata("functionType/suspendWithDefaultValues.kt")
    fun `functionType suspendWithDefaultValues +removeSuspend`() = test<KaFunctionType> { type ->
        type.copy {
            isSuspend = false
        }
    }

    @Test
    @TestMetadata("functionType/reflectWithDefaultValues.kt")
    fun `functionType reflectWithDefaultValues +removeReflect`() = test<KaFunctionType> { type ->
        type.copy {
            isReflectType = false
        }
    }

    @Test
    @TestMetadata("functionType/reflectAndSuspendWithDefaultValues.kt")
    fun `functionType reflectAndSuspendWithDefaultValues +removeSuspendAndReflect`() = test<KaFunctionType> { type ->
        type.copy {
            isSuspend = false
            isReflectType = false
        }
    }

    @Test
    @TestMetadata("functionType/fourIntValueParameters.kt")
    fun `functionType fourIntValueParameters +addReceiver`() = test<KaFunctionType> { type ->
        type.copy {
            receiverType = typeCreator.classType(StandardClassIds.String)
        }
    }

    @Test
    @TestMetadata("functionType/basicFunWithIntReturnTypeAndReceiver.kt")
    fun `functionType basicFunWithIntReturnTypeAndReceiver +removeReceiver`() = test<KaFunctionType> { type ->
        type.copy {
            receiverType = null
        }
    }

    @Test
    @TestMetadata("functionType/withContextParameterReceiverAndValueParameter.kt")
    fun `functionType withContextParameterReceiverAndValueParameter +makeSuspend`() = test<KaFunctionType> { type ->
        type.copy {
            isSuspend = true
        }
    }

    @Test
    @TestMetadata("functionType/basicFunWithIntReturnType.kt")
    fun `functionType basicFunWithIntReturnType +addAnnotation`() = test<KaFunctionType> { type ->
        type.copy {
            annotation(ClassId.fromString("Anno"))
        }
    }

    @Test
    @TestMetadata("functionType/basicFunWithIntReturnType.kt")
    fun `functionType basicFunWithIntReturnType +addContextParameter`() = test<KaFunctionType> { type ->
        type.copy {
            contextParameter(typeCreator.classType(StandardClassIds.String))
        }
    }

    @Test
    @TestMetadata("functionType/withSingleContextParameter.kt")
    fun `functionType withSingleContextParameter +makeSuspend`() = test<KaFunctionType> { type ->
        type.copy {
            isSuspend = true
        }
    }

    @Test
    @TestMetadata("functionType/basicFunWithIntReturnType.kt")
    fun `functionType basicFunWithIntReturnType +changeReturnType`() = test<KaFunctionType> { type ->
        type.copy {
            returnType = typeCreator.classType(StandardClassIds.String)
        }
    }

    @Test
    @TestMetadata("functionType/fourIntValueParameters.kt")
    fun `functionType fourIntValueParameters +addAttributeAnnotations`() = test<KaFunctionType> { type ->
        type.copy {
            annotations(ATTRIBUTE_ANNOTATION_CLASS_IDS)
        }
    }

    @Test
    @TestMetadata("functionType/fourIntValueParameters.kt")
    fun `functionType fourIntValueParameters +replaceValueParameters`() = test<KaFunctionType> { type ->
        type.copy {
            valueParameters = emptyList()
            valueParameter(Name.identifier("str"), typeCreator.classType(StandardClassIds.String))
        }
    }

    @Test
    @TestMetadata("functionType/fourIntValueParameters.kt")
    fun `functionType fourIntValueParameters +reverseValueParameters`() = test<KaFunctionType> { type ->
        type.copy {
            valueParameters = valueParameters.asReversed()
        }
    }

    @Test
    @TestMetadata("functionType/fourIntValueParameters.kt")
    fun `functionType fourIntValueParameters +selfReassignedValueParameters`() = test<KaFunctionType> { type ->
        type.copy {
            valueParameters = valueParameters
        }
    }

    @Test
    @TestMetadata("functionType/functionWithMaxArity.kt")
    fun `functionType functionWithMaxArity +makeSuspend`() = test<KaFunctionType> { type ->
        type.copy {
            isSuspend = true
        }
    }

    @Test
    @TestMetadata("functionType/functionWithMaxArity.kt")
    fun `functionType functionWithMaxArity +addReceiver`() = test<KaFunctionType> { type ->
        type.copy {
            receiverType = typeCreator.classType(StandardClassIds.String)
        }
    }

    @Test
    @TestMetadata("functionType/withContextParameterReceiverAndValueParameter.kt")
    fun `functionType withContextParameterReceiverAndValueParameter +clearContextParameters`() = test<KaFunctionType> { type ->
        type.copy {
            contextParameters = emptyList()
        }
    }

    @Test
    @TestMetadata("functionType/withContextParameterReceiverAndValueParameter.kt")
    fun `functionType withContextParameterReceiverAndValueParameter +selfReassignedContextParameters`() = test<KaFunctionType> { type ->
        type.copy {
            contextParameters = contextParameters
        }
    }

    @Test
    @TestMetadata("functionType/withContextParameterReceiverAndValueParameter.kt")
    fun `functionType withContextParameterReceiverAndValueParameter +restoreSavedParameters`() = test<KaFunctionType> { type ->
        type.copy {
            val savedContextParameters = contextParameters
            val savedValueParameters = valueParameters
            contextParameters = emptyList()
            valueParameters = emptyList()
            contextParameters = savedContextParameters
            valueParameters = savedValueParameters
        }
    }

    // endregion

    // region KaTypeParameterType modifications

    @Test
    @TestMetadata("typeParameterType/regularMakeNullable.kt")
    fun `typeParameterType regularMakeNullable +markNotNull`() = test<KaTypeParameterType> { type ->
        type.copy {
            isMarkedNullable = false
        }
    }

    @Test
    @TestMetadata("typeParameterType/reified.kt")
    fun `typeParameterType reified +markNullable`() = test<KaTypeParameterType> { type ->
        type.copy {
            isMarkedNullable = true
        }
    }

    @Test
    @TestMetadata("typeParameterType/withAnnotations.kt")
    fun `typeParameterType withAnnotations +addAnnotation`() = test<KaTypeParameterType> { type ->
        type.copy {
            annotation(ClassId.fromString("MyAnno4"))
        }
    }

    @Test
    @TestMetadata("typeParameterType/withAnnotations.kt")
    fun `typeParameterType withAnnotations +markNullable`() = test<KaTypeParameterType> { type ->
        type.copy {
            isMarkedNullable = true
        }
    }

    // endregion
}

/**
 * Marks [this] type as nullable and checks that marking the result as not-null gives back exactly [this] type,
 * including the synthetic type arguments of local classes that the [qualifiers][KaClassType.qualifiers] do not show.
 */
context(_: KaSession)
private fun KaUsualClassType.markNullableCheckingRoundTrip(): KaUsualClassType {
    val nullableType = copy { isMarkedNullable = true }
    val roundTripType = nullableType.copy { isMarkedNullable = false }
    check(roundTripType == this) { "Copying `$this` changed it to `$roundTripType`" }
    return nullableType
}

/**
 * The base test checking type modification.
 * It reuses the existing infrastructure for DSL-based type creation tests ([AbstractTypeCreatorDslTest]).
 * Specifically, it creates the initial type using one of [DslTypeCreationTestCases], then it performs modification, and checks the
 * text representation of the resulting type.
 *
 * Tests should have the following naming: "<directoryName> <testDataFileName> +<modificationName>"
 * (modification component is separated with a plus sign), where `testDataFileName` is a base name of the test (without '.kt' or '.kts').
 */
abstract class AbstractTypeModificationDslTestBase(testDirPathString: String) : AbstractAnalysisApiExecutionTest(testDirPathString) {
    override val additionalDirectives: List<DirectivesContainer>
        get() = super.additionalDirectives + listOf(TypeCreatorDslTestRenderer.Directives)

    private companion object {
        private val TEST_NAME_REGEX = Regex("(\\w+) (\\w+) \\+(\\w+)")
    }

    @AnalysisApiTestEnvironmentStorage
    private lateinit var environment: AnalysisApiExecutionTestEnvironment

    protected fun <T : KaType> test(block: context(KaSession) (T) -> Any?) {
        val testMethodName = environment.testServices.testInfo.methodName
        val [directoryName, testDataFileName, modificationName] = TEST_NAME_REGEX.matchEntire(testMethodName)?.destructured
            ?: error("Expected test name format: 'directoryName testDataFileName +modificationName'")

        val mainFile = environment.mainFile ?: fail("Main file not found")
        val actualText = copyAwareAnalyzeForTest(mainFile) {
            TypeCreatorDslTestRenderer.createdTypePresentation(
                mainFile,
                environment.testServices,
                directoryName,
                testDataFileName
            ) { value ->
                requireNotNull(value)
                @Suppress("UNCHECKED_CAST")
                block(value as T)
            }
        }

        environment.testServices.assertions.assertEqualsToTestOutputFile(actualText, extension = ".$modificationName.txt")
    }
}
