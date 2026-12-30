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
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.PhaserState
import org.jetbrains.kotlin.config.runJvmLoweringsUnconditionally
import org.jetbrains.kotlin.ir.declarations.IrFile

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

    ::SpecialAccessLowering,

    ::TypeSwitchLowering,
)

internal val triggerOrdinalToLoweringIndex = IntArray(JvmLoweringTrigger.entries.size).apply {
    for (trigger in JvmLoweringTrigger.entries) {
        this[trigger.ordinal] = jvmFilePhases.indexOfFirst { it.loweringClass == trigger.loweringClass }
    }
}

private val jvmModulePhases2 = createModulePhases(
    ::GenerateMultifileFacades,
    ::ResolveInlineCalls,
    ::JvmIrValidationAfterLoweringPhase,
)

private object JvmFileLowerings : PerformByIrFilePhase<JvmBackendContext>(jvmFilePhases) {
    override fun lowerFile(phaseConfig: PhaseConfig, phaserState: PhaserState, context: JvmBackendContext, irFile: IrFile) {
        if (context.configuration.runJvmLoweringsUnconditionally) {
            return super.lowerFile(phaseConfig, phaserState, context, irFile)
        }

        val collector = JvmLoweringTriggerCollector(context)
        val gatedPhaseCount = JvmLoweringTrigger.entries.size
        var nextPhaseIndex = -1
        for ([index, phase] in jvmFilePhases.withIndex()) {
            if (index == gatedPhaseCount) break
            if (nextPhaseIndex < 0) nextPhaseIndex = collector.collect(irFile, index) ?: break
            if (index != nextPhaseIndex) continue
            phase.invoke(phaseConfig, phaserState, context, irFile)
            nextPhaseIndex = -1
        }
        for (index in gatedPhaseCount until jvmFilePhases.size) {
            jvmFilePhases[index].invoke(phaseConfig, phaserState, context, irFile)
        }
    }
}

val jvmLoweringPhases = jvmModulePhases1 + JvmFileLowerings + jvmModulePhases2

@TestOnly
internal fun getJvmLoweringPhaseListsForTests(): List<List<AnyNamedPhase>> =
    listOf(jvmModulePhases1, jvmFilePhases, jvmModulePhases2)
