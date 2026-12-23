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

private fun jvmFilePhases(forEvaluator: Boolean) = createFilePhases(
    ::ConstEvaluationLowering,
    ::TypeAliasAnnotationMethodsLowering,

    ::PatchLambdaOffsetsLowering,

    ::JvmVersionOverloadsLowering,
    ::JvmOverloadsAnnotationLowering,
    ::MainMethodGenerationLowering,

    ::PrepareCallableReferencesForInlining,
    ::MarkEscapingPrivateInlineFunctions,
    ::AnnotationLowering,
    ::JvmAnnotationImplementationLowering,
    ::PolymorphicSignatureLowering,
    ::VarargLowering,

    ::JvmLateinitLowering,
    ::JvmTailrecCheckerLowering,
    ::JvmTailrecLowering,
    ::JvmUnionTypeLowering,
    ::JvmInventNamesForLocalClasses,

    ::DirectInvokeLowering,
    ::FunctionReferenceLowering,

    ::SuspendLambdaLowering,
    ::PropertyReferenceDelegationLowering,
    ::SingletonOrConstantDelegationLowering,
    ::PropertyReferenceLowering,
    ::ArrayConstructorLowering,

    // TODO: merge the next three phases together, as visitors behave incorrectly between them
    //  (backing fields moved out of companion objects are reachable by two paths):
    ::MoveOrCopyCompanionObjectFieldsLowering,
    ::JvmPropertiesLowering,
    ::RemapObjectFieldAccesses,

    ::AnonymousObjectSuperConstructorLowering,
    ::JvmBuiltInsLowering,

    ::RangeContainsLowering,
    ::ForLoopsLowering,
    ::CollectionStubMethodLowering,
    ::JvmSingleAbstractMethodLowering,
    ::JvmInlineClassLowering,

    ::MappedEnumWhenLowering,

    ::AssertionLowering,
    ::JvmReturnableBlockLowering,
    ::SingletonReferencesLowering,
    ::JvmSharedVariablesLowering,

    ::JvmInventNamesForLocalFunctions,
    ::JvmLocalDeclarationsLowering,
    ::JvmLocalDeclarationPopupLowering,

    ::StaticCallableReferenceLowering,

    ::JvmDefaultConstructorLowering,

    ::FlattenStringConcatenationLowering,
    ::JvmStringConcatenationLowering,

    ::JvmDefaultArgumentStubGenerator,
    ::JvmDefaultParameterInjector,
    ::JvmDefaultParameterCleaner,

    ::JvmInterfacePrivateFieldsLowering,
    ::InterfaceLowering,
    ::InheritedDefaultMethodsOnClassesLowering,
    ::GenerateJvmDefaultCompatibilityBridges,
    ::InterfaceSuperCallsLowering,
    ::InterfaceDefaultCallsLowering,
    ::InterfaceObjectCallsLowering,

    ::TailCallOptimizationLowering,
    ::AddContinuationLowering,

    ::JvmInnerClassesLowering,
    ::JvmInnerClassesMemberBodyLowering,
    ::JvmInnerClassConstructorCallsLowering,

    ::EnumClassLowering,
    ::EnumExternalEntriesLowering,
    ::ObjectClassLowering,
    ::IndyLambdaMetafactoryLowering,
    ::StaticInitializersLowering,
    ::UniqueLoopLabelsLowering,
    ::JvmInitializersLowering,
    ::JvmInitializersCleanupLowering,
    ::FunctionNVarargBridgeLowering,
    ::JvmStaticInCompanionLowering,
    ::StaticDefaultFunctionLowering,
    ::BridgeLowering,
    ::SyntheticAccessorLowering,

    ::JvmArgumentNullabilityAssertionsLowering,
    ::ToArrayLowering,
    ::JvmSafeCallChainFoldingLowering,
    ::JvmOptimizationLowering,
    ::AdditionalClassAnnotationLowering,
    ::RecordEnclosingMethodsLowering,
    ::TypeOperatorLowering,
    ::ReplaceKFunctionInvokeWithFunctionInvoke,
    ::JvmKotlinNothingValueExceptionLowering,
    ::MakePropertyDelegateMethodsStaticLowering,
    ::ReplaceNumberToCharCallSitesLowering,

    ::RenameFieldsLowering,
    ::FakeLocalVariablesForBytecodeInlinerLowering,
    // Only the debugger's expression evaluator needs reflective access to otherwise inaccessible members.
    ::SpecialAccessLowering.takeIf { forEvaluator },

    ::TypeSwitchLowering,
)

private val jvmModulePhases2 = createModulePhases(
    ::GenerateMultifileFacades,
    ::ResolveInlineCalls,
    ::JvmIrValidationAfterLoweringPhase,
)

private fun createJvmLoweringPhases(forEvaluator: Boolean) = buildList {
    addAll(jvmModulePhases1)
    add(PerformByIrFilePhase(jvmFilePhases(forEvaluator)))
    addAll(jvmModulePhases2)
}

val jvmLoweringPhases = createJvmLoweringPhases(forEvaluator = false)
// Lazy as we do not need this instance unless we run under evaluate expression in debugger.
val jvmEvaluatorLoweringPhases by lazy { createJvmLoweringPhases(forEvaluator = true) }
