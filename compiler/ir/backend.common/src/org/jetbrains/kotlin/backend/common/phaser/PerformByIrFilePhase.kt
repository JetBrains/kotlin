/*
 * Copyright 2010-2021 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.backend.common.phaser

import com.intellij.openapi.progress.ProgressManager
import org.jetbrains.kotlin.backend.common.BackendException
import org.jetbrains.kotlin.backend.common.LoweringContext
import org.jetbrains.kotlin.config.phaser.*
import org.jetbrains.kotlin.ir.IrElementKinds
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled

class PerformByIrFilePhase<Context : LoweringContext>(
    private val lower: List<NamedCompilerPhase<Context, IrFile, IrFile>>,
    private val triggers: Map<String, FilePhaseTrigger> = emptyMap(),
    private val featureInvalidatingPhases: Set<String> = emptySet(),
) : NamedCompilerPhase<Context, IrModuleFragment, IrModuleFragment>(name = "PerformByIrFilePhase") {
    override fun outputIfNotEnabled(
        phaseConfig: PhaseConfig, phaserState: PhaserState, context: Context, input: IrModuleFragment,
    ): IrModuleFragment {
        return input
    }

    private var createdFeatures = 0L

    override fun phaseBody(context: Context, input: IrModuleFragment): IrModuleFragment {
        shouldNotBeCalled()
    }

    override fun invoke(
        phaseConfig: PhaseConfig, phaserState: PhaserState, context: Context, input: IrModuleFragment
    ): IrModuleFragment {
        val skipMode = FilePhaseSkipMode.current()
        val instrumented = LoweringProfiler.enabled || skipMode != FilePhaseSkipMode.OFF || FilePhaseSkipping.oracle()
        if (skipMode != FilePhaseSkipMode.OFF) {
            IrElementKinds.created = 0L
            IrElementKinds.pending.clear()
            createdFeatures = 0L
        }
        for (irFile in input.files) {
            try {
                ProgressManager.checkCanceled()
                if (instrumented) {
                    runInstrumented(skipMode, phaseConfig, phaserState, context, irFile)
                } else {
                    for (phase in lower) {
                        phase.invoke(phaseConfig, phaserState, context, irFile)
                    }
                }
            } catch (e: Throwable) {
                BackendException.report(e, "IR lowering", irFile.fileEntry.name) { offset ->
                    irFile.fileEntry.takeIf { it.supportsDebugInfo }?.let {
                        val (line, column) = it.getLineAndColumnNumbers(offset)
                        line to column
                    }
                }
            }
        }

        // TODO: no guarantee that module identity is preserved by `lower`
        return input
    }

    private fun runInstrumented(
        skipMode: FilePhaseSkipMode, phaseConfig: PhaseConfig, phaserState: PhaserState, context: Context, irFile: IrFile,
    ) {
        val useFeatures = FilePhaseSkipping.useFeatures()
        val verify = FilePhaseSkipping.verify()
        val oracle = FilePhaseSkipping.oracle()
        LoweringProfiler.measureEmptyTraversals(irFile, "before")

        var scannedKinds = 0L
        var scannedFeatures = 0L
        var featuresStale = false
        fun scan(name: String) {
            val scanner = IrFileSummaryScanner(useFeatures)
            LoweringProfiler.measure(name) { irFile.acceptVoid(scanner) }
            scannedKinds = scanner.kinds
            scannedFeatures = scanner.features
            featuresStale = false
        }

        fun flushPending() {
            val pending = IrElementKinds.pending
            if (pending.isEmpty()) return
            var features = createdFeatures
            for (i in pending.indices) features = IrElementFeatures.addFeaturesOf(pending[i], features)
            createdFeatures = features
            pending.clear()
        }

        val tracking = skipMode != FilePhaseSkipMode.OFF
        if (tracking) {
            scan("<summary scan>")
            if (skipMode != FilePhaseSkipMode.MONOTONE) {
                IrElementKinds.created = 0L
                createdFeatures = 0L
            }
            IrElementKinds.bufferedKinds = if (useFeatures) IrElementFeatures.baseUnion else 0L
            IrElementKinds.trackingThread = Thread.currentThread()
        }
        try {
            var fingerprint = if (oracle) FilePhaseSkipping.fingerprint(irFile) else null
            for (phase in lower) {
                val trigger = if (tracking && skipMode != FilePhaseSkipMode.TRACK_ONLY) triggers[phase.name] else null
                var skip = false
                if (trigger != null) {
                    LoweringProfiler.measure("<skip decisions>") {
                        if (useFeatures && trigger.hasFeatures) {
                            flushPending()
                            if (featuresStale && !trigger.isTriggered(IrElementKinds.created or scannedKinds, 0L, true)) {
                                scan("<summary rescan>")
                            }
                        }
                        skip = !trigger.isTriggered(
                            scannedKinds or IrElementKinds.created, scannedFeatures or createdFeatures, useFeatures
                        )
                    }
                }
                if (skip) {
                    LoweringProfiler.count("skipped|" + phase.name, 1)
                    if (verify) {
                        val before = FilePhaseSkipping.fingerprint(irFile)
                        val createdBefore = IrElementKinds.createdCount
                        phase.invoke(phaseConfig, phaserState, context, irFile)
                        if (before != FilePhaseSkipping.fingerprint(irFile) || createdBefore != IrElementKinds.createdCount) {
                            reportViolation(
                                "SKIP VIOLATION: ${phase.name} was skipped for ${irFile.fileEntry.name} but changes it " +
                                        "or creates elements", scannedKinds, scannedFeatures
                            )
                        }
                    }
                    continue
                }
                if (oracle) {
                    val start = System.nanoTime()
                    val createdBefore = IrElementKinds.createdCount
                    phase.invoke(phaseConfig, phaserState, context, irFile)
                    val nanos = System.nanoTime() - start
                    val after = FilePhaseSkipping.fingerprint(irFile)
                    val kind = if (after == fingerprint) "noop" else "changed"
                    LoweringProfiler.entry("$kind|${phase.name}").let {
                        it.nanos += nanos
                        it.count++
                    }
                    if (kind == "noop" && IrElementKinds.createdCount != createdBefore) {
                        LoweringProfiler.count("noop but created elements|" + phase.name, 1)
                    }
                    fingerprint = after
                } else {
                    LoweringProfiler.measure(phase.name) { phase.invoke(phaseConfig, phaserState, context, irFile) }
                }
                if (tracking && phase.name in featureInvalidatingPhases) featuresStale = true
                if (verify && tracking) {
                    // The summary must cover everything a fresh scan finds, whatever the phase did.
                    val fresh = IrFileSummaryScanner(useFeatures)
                    irFile.acceptVoid(fresh)
                    flushPending()
                    val missingKinds = fresh.kinds and (scannedKinds or IrElementKinds.created).inv()
                    val missingFeatures =
                        if (featuresStale) 0L else fresh.features and (scannedFeatures or createdFeatures).inv()
                    if (missingKinds != 0L || missingFeatures != 0L) {
                        reportViolation(
                            "STALE SUMMARY after ${phase.name} in ${irFile.fileEntry.name}: " +
                                    "missing kinds: ${IrElementKinds.describe(missingKinds)}; " +
                                    "missing features: ${IrElementFeatures.describe(missingFeatures)}",
                            scannedKinds, scannedFeatures
                        )
                        scannedKinds = scannedKinds or missingKinds
                        scannedFeatures = scannedFeatures or missingFeatures
                    }
                }
            }
        } finally {
            if (tracking) {
                IrElementKinds.trackingThread = null
                flushPending()
            }
        }
        LoweringProfiler.measureEmptyTraversals(irFile, "after")
    }

    private fun reportViolation(message: String, scannedKinds: Long, scannedFeatures: Long) {
        val details = "$message; scanned kinds: ${IrElementKinds.describe(scannedKinds)}; " +
                "created kinds: ${IrElementKinds.describe(IrElementKinds.created)}; " +
                "scanned features: ${IrElementFeatures.describe(scannedFeatures)}; " +
                "created features: ${IrElementFeatures.describe(createdFeatures)}"
        FilePhaseSkipping.violations += details
        System.err.println(details)
    }

    override fun getNamedSubphases(startDepth: Int): List<Pair<Int, NamedCompilerPhase<Context, *, *>>> =
        lower.flatMap { it.getNamedSubphases(startDepth) }
}
