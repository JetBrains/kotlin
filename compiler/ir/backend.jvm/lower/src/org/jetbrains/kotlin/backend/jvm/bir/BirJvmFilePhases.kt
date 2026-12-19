/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.jvm.bir

import org.jetbrains.kotlin.backend.common.phaser.FilePhaseRunReplacement
import org.jetbrains.kotlin.backend.common.phaser.LoweringProfiler
import org.jetbrains.kotlin.backend.jvm.JvmBackendContext
import org.jetbrains.kotlin.bir.BirIndexSchema
import org.jetbrains.kotlin.bir.BirSession
import org.jetbrains.kotlin.bir.BirUnsupportedElementException
import org.jetbrains.kotlin.config.JvmWhenGenerationScheme
import org.jetbrains.kotlin.ir.declarations.IrFile
import java.io.File

/**
 * The file lowerings that have an implementation on BIR, in the order of the phase list.
 * They replace a contiguous run of IR file lowerings, so a file is converted to BIR once and back once.
 */
private val birPhaseConstructors: List<(BirJvmContext) -> BirLoweringPhase> = listOf(
    ::BirBridgeLowering,
    ::BirSyntheticAccessorLowering,
    ::BirArgumentNullabilityAssertionsLowering,
    ::BirToArrayLowering,
    ::BirSafeCallChainFoldingLowering,
    ::BirJvmOptimizationLowering,
    ::BirAdditionalClassAnnotationLowering,
    ::BirRecordEnclosingMethodsLowering,
    ::BirTypeOperatorLowering,
    ::BirReplaceKFunctionInvokeWithFunctionInvoke,
    ::BirKotlinNothingValueExceptionLowering,
    ::BirMakePropertyDelegateMethodsStaticLowering,
    ::BirReplaceNumberToCharCallSitesLowering,
    ::BirRenameFieldsLowering,
    ::BirFakeLocalVariablesForBytecodeInlinerLowering,
)

/**
 * The names of the IR lowerings that the BIR lowerings replace, in the same order.
 */
private val birPhaseNames: List<String> = listOf(
    "BridgeLowering",
    "SyntheticAccessorLowering",
    "JvmArgumentNullabilityAssertionsLowering",
    "ToArrayLowering",
    "JvmSafeCallChainFoldingLowering",
    "JvmOptimizationLowering",
    "AdditionalClassAnnotationLowering",
    "RecordEnclosingMethodsLowering",
    "TypeOperatorLowering",
    "ReplaceKFunctionInvokeWithFunctionInvoke",
    "JvmKotlinNothingValueExceptionLowering",
    "MakePropertyDelegateMethodsStaticLowering",
    "ReplaceNumberToCharCallSitesLowering",
    "RenameFieldsLowering",
    "FakeLocalVariablesForBytecodeInlinerLowering",
)

/**
 * IR lowerings at the end of the run that have no implementation on BIR. Each of them does nothing unless a certain
 * compiler configuration is set, and with such a configuration BIR is not used at all.
 */
private val inactiveIrPhases = listOf("SpecialAccessLowering", "TypeSwitchLowering")

/**
 * Runs lowerings on BIR when the system property `kotlin.bir.lowering` is `true`.
 *
 * `kotlin.bir.lowering=roundtrip` only converts every file to BIR and back, writing every element, before the replaced run.
 * `kotlin.bir.index=false` and `kotlin.bir.backrefs=false` switch off the element index and the back references;
 * queries then walk the tree. `kotlin.bir.reuse=false` makes the conversion back write every element
 * instead of only the changed ones.
 *
 * The environment variable `KOTLIN_BIR_LOWERING` is used when the property is not set, which is how the mode reaches
 * the JVMs of tests; `KOTLIN_BIR_LOWERING=fail` makes every compilation fail, to check that it does reach them.
 * `KOTLIN_BIR_LOWERING_LOG` names a file that gets a line for every compilation and for every file that is not lowered on BIR.
 */
object BirJvmFilePhaseRun : FilePhaseRunReplacement<JvmBackendContext> {
    override fun phaseNames(context: JvmBackendContext): Set<String> = state(context).phaseNames

    override fun lower(context: JvmBackendContext, irFile: IrFile): Boolean = state(context).lower(irFile)

    private fun state(context: JvmBackendContext): BirJvmFilePhases =
        context.birLoweringState as BirJvmFilePhases? ?: BirJvmFilePhases(context).also { context.birLoweringState = it }
}

private class BirJvmFilePhases(irContext: JvmBackendContext) {
    private val mode: String? = System.getProperty("kotlin.bir.lowering") ?: System.getenv("KOTLIN_BIR_LOWERING")
    private val log: File? = System.getenv("KOTLIN_BIR_LOWERING_LOG")?.let(::File)
    private val isSupportedConfiguration =
        irContext.evaluatorData == null && irContext.config.whenGenerationScheme != JvmWhenGenerationScheme.INDY
    private val isRoundTrip = mode == "roundtrip"
    private val isEnabled = (mode == "true" || isRoundTrip) && isSupportedConfiguration

    /** The number of lowerings at the start of the run that are left to IR, to measure shorter runs. */
    private val firstPhase = System.getProperty("kotlin.bir.from")?.toInt() ?: 0
    private val measuresHeap = System.getProperty("kotlin.bir.heap") == "true"

    val phaseNames: Set<String> = LinkedHashSet(birPhaseNames.drop(firstPhase) + inactiveIrPhases)

    private val context = BirJvmContext(irContext)
    private val phases: List<BirLoweringPhase> =
        if (isEnabled && !isRoundTrip) birPhaseConstructors.drop(firstPhase).map { it(context) } else emptyList()
    private val session = BirSession(
        BirIndexSchema(context.keys),
        indexEnabled = System.getProperty("kotlin.bir.index") != "false",
        backReferencesEnabled = System.getProperty("kotlin.bir.backrefs") != "false",
    ).also {
        context.session = it
        it.bir2Ir.reuseUnchanged = System.getProperty("kotlin.bir.reuse") != "false" && !isRoundTrip
    }

    init {
        check(mode != "fail") { "BIR lowering is set to fail" }
        log?.appendText("compilation enabled=$isEnabled supported=$isSupportedConfiguration\n")
        check(!isEnabled || isRoundTrip || phases.map { it.replaces } == birPhaseNames.drop(firstPhase)) {
            "The BIR lowerings do not match the replaced run of IR lowerings"
        }
    }

    private var maxBytesAllocatedByConversion = 0L

    private var heapAtFileStart = 0L
    private var maxHeapOfOneTree = 0L

    private fun usedHeapAfterGc(): Long {
        System.gc()
        val runtime = Runtime.getRuntime()
        return runtime.totalMemory() - runtime.freeMemory()
    }

    fun lower(irFile: IrFile): Boolean {
        if (measuresHeap) {
            // The value of the counter is the heap in use when the last file reaches the run; with BIR it includes
            // the views of declarations of dependencies kept so far.
            val used = usedHeapAfterGc()
            LoweringProfiler.count("heap in use at the start of the run for the last file", used - heapAtFileStart)
            heapAtFileStart = used
        }
        if (!isEnabled) return false
        val previous = BirSession.current
        BirSession.current = session
        try {
            val allocatedBefore = if (LoweringProfiler.enabled) LoweringProfiler.allocatedBytes() else 0L
            val file = try {
                LoweringProfiler.measure("<bir convert in>") { session.convert(irFile) }
            } catch (e: BirUnsupportedElementException) {
                session.dispose()
                LoweringProfiler.count("bir unsupported files", 1)
                LoweringProfiler.count("bir unsupported: " + e.message, 1)
                log?.appendText("fallback ${e.message}\n")
                return false
            }
            if (LoweringProfiler.enabled) {
                // An upper bound of the size of the BIR tree of the largest file; the counter is the maximum over the files.
                val allocated = LoweringProfiler.allocatedBytes() - allocatedBefore
                if (allocated > maxBytesAllocatedByConversion) {
                    LoweringProfiler.count("bir max bytes allocated converting one file", allocated - maxBytesAllocatedByConversion)
                    maxBytesAllocatedByConversion = allocated
                }
            }
            LoweringProfiler.measure("<bir index build>") { session.buildIndex() }
            if (measuresHeap) {
                val retained = usedHeapAfterGc() - heapAtFileStart
                if (retained > maxHeapOfOneTree) {
                    LoweringProfiler.count("bir max heap retained by the tree of one file", retained - maxHeapOfOneTree)
                    maxHeapOfOneTree = retained
                }
            }
            for (phase in phases) {
                LoweringProfiler.measure(phase.replaces) { phase.lower(file) }
            }
            LoweringProfiler.measure("<bir convert out>") { session.convertBack() }
            LoweringProfiler.count("bir written elements", session.bir2Ir.writtenElements)
            session.bir2Ir.writtenElements = 0
            return !isRoundTrip
        } finally {
            BirSession.current = previous
        }
    }
}
