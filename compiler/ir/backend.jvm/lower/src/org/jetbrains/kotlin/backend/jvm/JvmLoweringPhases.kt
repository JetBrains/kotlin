/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm

import org.jetbrains.annotations.TestOnly
import org.jetbrains.kotlin.backend.common.lower.*
import org.jetbrains.kotlin.backend.common.lower.loops.ForLoopsLowering
import org.jetbrains.kotlin.backend.common.phaser.PerformByIrFilePhase
import org.jetbrains.kotlin.backend.common.phaser.createFilePhases
import org.jetbrains.kotlin.backend.common.phaser.createModulePhases
import org.jetbrains.kotlin.backend.jvm.lower.*
import org.jetbrains.kotlin.config.phaser.AnyNamedPhase

private val jvmModulePhases1 = createModulePhases(
    ::JvmUpgradeCallableReferences,
    ::ExternalPackageParentPatcherLowering,
    ::FragmentSharedVariablesLowering,
    ::ProcessOptionalAnnotations,
    ::ExpectDeclarationsRemoveLowering,
    ::FileClassLowering,
    ::JvmStaticInObjectLowering,
    ::RepeatedAnnotationLowering,
)

private val jvmFilePhases = createFilePhases(
    ::ConstEvaluationLowering,
    ::JvmLoweringTriggerCollector,
    ::TypeAliasAnnotationMethodsLowering, // gated

    ::PatchLambdaOffsetsLowering, // gated

    ::JvmVersionOverloadsLowering, // gated
    ::JvmOverloadsAnnotationLowering, // gated
    ::MainMethodGenerationLowering, // gated

    ::PrepareCallableReferencesForInlining, // gated
    ::MarkEscapingPrivateInlineFunctions,
    ::AnnotationLowering, // gated
    ::JvmAnnotationImplementationLowering, // gated
    ::PolymorphicSignatureLowering, // gated
    ::VarargLowering, // gated

    ::JvmLateinitLowering, // gated
    ::JvmInventNamesForLocalClasses,

    ::DirectInvokeLowering, // gated
    ::FunctionReferenceLowering,

    ::SuspendLambdaLowering, // gated
    ::PropertyReferenceDelegationLowering, // gated
    ::SingletonOrConstantDelegationLowering, // gated
    ::PropertyReferenceLowering, // gated
    ::ArrayConstructorLowering, // gated

    // TODO: merge the next three phases together, as visitors behave incorrectly between them
    //  (backing fields moved out of companion objects are reachable by two paths):
    ::MoveOrCopyCompanionObjectFieldsLowering, // gated
    ::JvmPropertiesLowering,
    ::RemapObjectFieldAccesses, // gated

    ::AnonymousObjectSuperConstructorLowering, // gated
    ::JvmBuiltInsLowering, // gated

    ::RangeContainsLowering, // gated
    ::ForLoopsLowering, // gated
    ::CollectionStubMethodLowering, // gated
    ::JvmSingleAbstractMethodLowering, // gated
    ::JvmInlineClassLowering, // gated
    ::JvmTailrecCheckerLowering, // gated
    ::JvmTailrecLowering, // gated

    ::MappedEnumWhenLowering, // gated

    ::AssertionLowering, // gated
    ::JvmReturnableBlockLowering, // gated
    ::SingletonReferencesLowering, // gated
    ::JvmSharedVariablesLowering,

    ::JvmInventNamesForLocalFunctions, // gated
    ::JvmLocalDeclarationsLowering, // gated
    ::JvmLocalDeclarationPopupLowering,

    ::StaticCallableReferenceLowering, // gated

    ::JvmDefaultConstructorLowering, // gated

    ::FlattenStringConcatenationLowering, // gated
    ::JvmStringConcatenationLowering, // gated

    ::JvmDefaultArgumentStubGenerator, // gated
    ::JvmDefaultParameterInjector, // gated
    ::JvmDefaultParameterCleaner, // gated

    ::JvmInterfacePrivateFieldsLowering, // gated
    ::InterfaceLowering, // gated
    ::InheritedDefaultMethodsOnClassesLowering, // gated
    ::GenerateJvmDefaultCompatibilityBridges, // gated
    ::InterfaceSuperCallsLowering,
    ::InterfaceDefaultCallsLowering, // gated
    ::InterfaceObjectCallsLowering, // gated

    ::TailCallOptimizationLowering, // gated
    ::AddContinuationLowering, // gated

    ::JvmInnerClassesLowering, // gated
    ::JvmInnerClassesMemberBodyLowering, // gated
    ::JvmInnerClassConstructorCallsLowering, // gated

    ::EnumClassLowering, // gated
    ::EnumExternalEntriesLowering, // gated
    ::ObjectClassLowering, // gated
    ::IndyLambdaMetafactoryLowering, // gated
    ::StaticInitializersLowering, // gated
    ::UniqueLoopLabelsLowering, // gated
    ::JvmInitializersLowering, // gated
    ::JvmInitializersCleanupLowering, // gated
    ::FunctionNVarargBridgeLowering, // gated
    ::JvmStaticInCompanionLowering, // gated
    ::StaticDefaultFunctionLowering, // gated
    ::BridgeLowering, // gated
    ::SyntheticAccessorLowering,

    ::JvmArgumentNullabilityAssertionsLowering, // gated
    ::ToArrayLowering, // gated
    ::JvmSafeCallChainFoldingLowering, // gated
    ::JvmOptimizationLowering,
    ::AdditionalClassAnnotationLowering, // gated
    ::RecordEnclosingMethodsLowering, // gated
    ::TypeOperatorLowering, // gated
    ::ReplaceKFunctionInvokeWithFunctionInvoke, // gated
    ::JvmKotlinNothingValueExceptionLowering, // gated
    ::MakePropertyDelegateMethodsStaticLowering, // gated
    ::ReplaceNumberToCharCallSitesLowering, // gated

    ::RenameFieldsLowering, // gated
    ::FakeLocalVariablesForBytecodeInlinerLowering, // gated

    ::SpecialAccessLowering, // gated

    ::TypeSwitchLowering, // gated
)

private val jvmModulePhases2 = createModulePhases(
    ::GenerateMultifileFacades,
    ::ResolveInlineCalls,
    ::JvmIrValidationAfterLoweringPhase,
)

val jvmLoweringPhases = jvmModulePhases1 + PerformByIrFilePhase(jvmFilePhases) + jvmModulePhases2

@TestOnly
internal fun getJvmLoweringPhaseListsForTests(): List<List<AnyNamedPhase>> =
    listOf(jvmModulePhases1, jvmFilePhases, jvmModulePhases2)
