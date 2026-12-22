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
import org.jetbrains.kotlin.config.phaser.NamedCompilerPhase
import org.jetbrains.kotlin.config.phaser.PhaseConfig
import org.jetbrains.kotlin.config.phaser.PhaserState
import org.jetbrains.kotlin.ir.declarations.IrFile
import java.util.EnumSet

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
    ::JvmTailrecCheckerLowering,
    ::JvmTailrecLowering,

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

private val jvmModulePhases2 = createModulePhases(
    ::GenerateMultifileFacades,
    ::ResolveInlineCalls,
    ::JvmIrValidationAfterLoweringPhase,
)

// Only the prefix with registered triggers needs a scan. The remaining phases run unconditionally.
private val filePhasesWithoutTriggers = jvmFilePhases.drop(JvmLoweringTrigger.entries.size)
private val filePhasesWithTriggers = jvmFilePhases.take(JvmLoweringTrigger.entries.size).map { phase ->
    phase to JvmLoweringTrigger.entries.single { it.loweringClass == phase.loweringClass }
}

internal fun runJvmFilePhases(
    phaseConfig: PhaseConfig,
    collectTriggers: (Set<JvmLoweringTrigger>) -> Set<JvmLoweringTrigger>,
    runPhase: (NamedCompilerPhase<JvmBackendContext, IrFile, IrFile>) -> Unit,
) {
    val remaining = EnumSet.noneOf(JvmLoweringTrigger::class.java)
    for ([phase, trigger] in filePhasesWithTriggers) {
        if (phaseConfig.isEnabled(phase)) remaining.add(trigger)
    }
    var triggers: Set<JvmLoweringTrigger>? = null
    for ([phase, trigger] in filePhasesWithTriggers) {
        if (trigger !in remaining) continue
        if (triggers == null) triggers = collectTriggers(remaining)
        val shouldRun = trigger in triggers
        remaining.remove(trigger)
        if (!shouldRun) continue

        runPhase(phase)
        // Any lowering can change the IR. Defer the next scan until a phase needs it.
        triggers = null
    }
    for (phase in filePhasesWithoutTriggers) {
        if (phaseConfig.isEnabled(phase)) runPhase(phase)
    }
}

private object JvmFileLowerings : PerformByIrFilePhase<JvmBackendContext>(jvmFilePhases) {
    override fun lowerFile(phaseConfig: PhaseConfig, phaserState: PhaserState, context: JvmBackendContext, irFile: IrFile) {
        val collector = JvmLoweringTriggerCollector(context)
        runJvmFilePhases(phaseConfig, { collector.collect(irFile, it, firstOnly = true) }) { phase ->
            phase.invoke(phaseConfig, phaserState, context, irFile)
        }
    }
}

val jvmLoweringPhases = jvmModulePhases1 + JvmFileLowerings + jvmModulePhases2

@TestOnly
internal fun getJvmLoweringPhaseListsForTests(): List<List<AnyNamedPhase>> =
    listOf(jvmModulePhases1, jvmFilePhases, jvmModulePhases2)
