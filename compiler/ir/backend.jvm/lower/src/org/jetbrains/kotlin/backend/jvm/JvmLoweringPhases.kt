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

private val triggerByLowering = JvmLoweringTrigger.entries.associateBy { it.loweringClass }

internal fun runJvmFilePhases(
    phaseConfig: PhaseConfig,
    collectTriggers: (Set<JvmLoweringTrigger>) -> Set<JvmLoweringTrigger>,
    runPhase: (NamedCompilerPhase<JvmBackendContext, IrFile, IrFile>) -> Unit,
) {
    val enabledPhases = jvmFilePhases.filter(phaseConfig::isEnabled)
    val remaining = enabledPhases.mapNotNullTo(EnumSet.noneOf(JvmLoweringTrigger::class.java)) { triggerByLowering[it.loweringClass] }
    var triggers: Set<JvmLoweringTrigger>? = null
    for (phase in enabledPhases) {
        val required = triggerByLowering[phase.loweringClass]
        if (required != null) {
            if (triggers == null) triggers = collectTriggers(remaining)
            val shouldRun = required in triggers
            remaining.remove(required)
            if (!shouldRun) continue
        }

        runPhase(phase)
        // Any lowering can change the IR. Defer the next scan until a phase needs it.
        triggers = null
    }
}

private object JvmFileLowerings : PerformByIrFilePhase<JvmBackendContext>(jvmFilePhases) {
    override fun lowerFile(phaseConfig: PhaseConfig, phaserState: PhaserState, context: JvmBackendContext, irFile: IrFile) {
        val collector = JvmLoweringTriggerCollector(context)
        runJvmFilePhases(phaseConfig, { collector.collect(irFile, it) }) { phase ->
            phase.invoke(phaseConfig, phaserState, context, irFile)
        }
    }
}

val jvmLoweringPhases = jvmModulePhases1 + JvmFileLowerings + jvmModulePhases2

@TestOnly
internal fun getJvmLoweringPhaseListsForTests(): List<List<AnyNamedPhase>> =
    listOf(jvmModulePhases1, jvmFilePhases, jvmModulePhases2)
