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
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrExternalPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.visitors.acceptVoid
import org.jetbrains.kotlin.utils.addToStdlib.shouldNotBeCalled

/**
 * An alternative implementation of contiguous runs of file phases. The implementation of a run is run instead of its phases
 * when it accepts the file.
 */
interface FilePhaseRunReplacement<in Context : LoweringContext> {
    /** The names of the phases of every replaced run, in the order of the phase list. The runs have no phases in common. */
    fun runs(context: Context): List<Set<String>>

    /**
     * Runs the replacement of all the phases of the run number [run] on [irFile].
     * Returns false, changing nothing, if the phases have to be run instead.
     */
    fun lower(context: Context, irFile: IrFile, run: Int): Boolean
}

class PerformByIrFilePhase<Context : LoweringContext>(
    private val lower: List<NamedCompilerPhase<Context, IrFile, IrFile>>,
    private val triggers: Map<String, FilePhaseTrigger> = emptyMap(),
    private val replacement: FilePhaseRunReplacement<Context>? = null,
) : NamedCompilerPhase<Context, IrModuleFragment, IrModuleFragment>(name = "PerformByIrFilePhase") {
    override fun outputIfNotEnabled(
        phaseConfig: PhaseConfig, phaserState: PhaserState, context: Context, input: IrModuleFragment,
    ): IrModuleFragment {
        return input
    }


    override fun phaseBody(context: Context, input: IrModuleFragment): IrModuleFragment {
        shouldNotBeCalled()
    }

    override fun invoke(
        phaseConfig: PhaseConfig, phaserState: PhaserState, context: Context, input: IrModuleFragment
    ): IrModuleFragment {
        val skipMode = FilePhaseSkipMode.current()
        val instrumented = LoweringProfiler.enabled || skipMode != FilePhaseSkipMode.OFF || FilePhaseSkipping.oracle()
        val startedTracking = skipMode != FilePhaseSkipMode.OFF && IrElementKinds.currentTracker() == null
        val tracker = if (startedTracking) IrElementKinds.startTracking() else IrElementKinds.currentTracker()
        if (tracker != null && skipMode != FilePhaseSkipMode.OFF) {
            // Whatever the module lowerings created may become part of any file.
            tracker.bufferedKinds = if (FilePhaseSkipping.useFeatures()) IrElementFeatures.baseUnion else 0L
            tracker.createdFeatures = 0L
            flushPending(tracker)
            tracker.carriedKinds = if (skipMode == FilePhaseSkipMode.SESSION) 0L else tracker.created
            tracker.carriedFeatures = if (skipMode == FilePhaseSkipMode.SESSION) 0L else tracker.createdFeatures
        }
        try {
            lowerFiles(skipMode, tracker, instrumented, phaseConfig, phaserState, context, input)
        } finally {
            if (startedTracking) IrElementKinds.stopTracking()
        }

        // TODO: no guarantee that module identity is preserved by `lower`
        return input
    }

    private fun flushPending(tracker: IrElementKinds.Tracker) {
        val pending = tracker.pending
        if (pending.isEmpty()) return
        LoweringProfiler.measure("<feature flush>") {
            tracker.suspended {
                var features = tracker.createdFeatures
                for (i in pending.indices) features = IrElementFeatures.addFeaturesOf(pending[i], features)
                tracker.createdFeatures = features
                pending.clear()
            }
        }
    }

    /**
     * Adds to the carried kinds and features those of the declarations created while [irFile] was lowered
     * whose parent chain does not end in [irFile].
     */
    private fun carryDeclarationsOfOtherFiles(tracker: IrElementKinds.Tracker, irFile: IrFile, useFeatures: Boolean) {
        val scanner = IrFileSummaryScanner(useFeatures)
        for (declaration in tracker.createdDeclarations) {
            var parent: Any? = declaration
            while (parent is IrDeclaration) {
                parent = try {
                    parent.parent
                } catch (_: IllegalStateException) {
                    null
                }
            }
            if (parent !== irFile && parent !is IrExternalPackageFragment) declaration.acceptVoid(scanner)
        }
        tracker.carriedKinds = tracker.carriedKinds or scanner.kinds
        tracker.carriedFeatures = tracker.carriedFeatures or scanner.features
    }

    private fun lowerFiles(
        skipMode: FilePhaseSkipMode, tracker: IrElementKinds.Tracker?, instrumented: Boolean,
        phaseConfig: PhaseConfig, phaserState: PhaserState, context: Context, input: IrModuleFragment,
    ) {
        for (irFile in input.files) {
            try {
                ProgressManager.checkCanceled()
                if (instrumented) {
                    runInstrumented(skipMode, tracker, phaseConfig, phaserState, context, irFile)
                } else {
                    var replaced = false
                    val replacedRuns = replacement?.runs(context).orEmpty()
                    for (phase in lower) {
                        val run = replacedRuns.indexOfFirst { phase.name in it }
                        if (replacement != null && run >= 0) {
                            if (phase.name == replacedRuns[run].first()) replaced = replacement.lower(context, irFile, run)
                            if (replaced) continue
                        }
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
    }

    private fun runInstrumented(
        skipMode: FilePhaseSkipMode, tracker: IrElementKinds.Tracker?, phaseConfig: PhaseConfig, phaserState: PhaserState, context: Context, irFile: IrFile,
    ) {
        val useFeatures = FilePhaseSkipping.useFeatures()
        val verify = FilePhaseSkipping.verify()
        val oracle = FilePhaseSkipping.oracle()
        LoweringProfiler.measureEmptyTraversals(irFile, "before")

        var scannedKinds = 0L
        var scannedFeatures = 0L
        fun scan(name: String) {
            val scanner = IrFileSummaryScanner(useFeatures)
            LoweringProfiler.measure(name) { tracker!!.suspended { irFile.acceptVoid(scanner) } }
            scannedKinds = scanner.kinds
            scannedFeatures = scanner.features
        }

        val tracking = skipMode != FilePhaseSkipMode.OFF && tracker != null
        if (tracking) {
            scan("<summary scan>")
            flushPending(tracker)
            tracker.created = 0L
            tracker.createdDeclarations.clear()
            tracker.createdFeatures = 0L
            scannedKinds = scannedKinds or tracker.carriedKinds
            scannedFeatures = scannedFeatures or tracker.carriedFeatures
        }
        try {
            var fingerprint = if (oracle) FilePhaseSkipping.fingerprint(irFile) else null
            var replaced = false
            val replacedRuns = replacement?.runs(context).orEmpty()
            for (phase in lower) {
                val run = replacedRuns.indexOfFirst { phase.name in it }
                if (replacement != null && run >= 0) {
                    if (phase.name == replacedRuns[run].first()) replaced = replacement.lower(context, irFile, run)
                    if (replaced) continue
                }
                val trigger = if (tracking && skipMode != FilePhaseSkipMode.TRACK_ONLY) triggers[phase.name] else null
                var skip = false
                if (trigger != null) {
                    if (useFeatures && trigger.hasFeatures) flushPending(tracker!!)
                    skip = !trigger.isTriggered(
                        scannedKinds or tracker!!.created, scannedFeatures or tracker.createdFeatures, useFeatures
                    )
                }
                if (skip) {
                    LoweringProfiler.count("skipped|" + phase.name, 1)
                    if (verify) {
                        val before = tracker!!.suspended { FilePhaseSkipping.fingerprint(irFile) }
                        val createdBefore = tracker.createdCount
                        phase.invoke(phaseConfig, phaserState, context, irFile)
                        val created = tracker.createdCount - createdBefore
                        val after = tracker.suspended { FilePhaseSkipping.fingerprint(irFile) }
                        if (before != after || created != 0L) {
                            val difference = before.commonPrefixWith(after).length.let {
                                if (before == after) "" else " first difference: '${before.drop(maxOf(0, it - 150)).take(300)}' -> " +
                                        "'${after.drop(maxOf(0, it - 150)).take(300)}'"
                            }
                            reportViolation(
                                tracker, "SKIP VIOLATION: ${phase.name} was skipped for ${irFile.fileEntry.name} but changes it " +
                                        "or creates elements (created: $created)$difference", scannedKinds, scannedFeatures
                            )
                        }
                    }
                    continue
                }
                if (oracle) {
                    val start = System.nanoTime()
                    val createdBefore = tracker?.createdCount ?: 0L
                    phase.invoke(phaseConfig, phaserState, context, irFile)
                    val nanos = System.nanoTime() - start
                    val after = FilePhaseSkipping.fingerprint(irFile)
                    val kind = if (after == fingerprint) "noop" else "changed"
                    LoweringProfiler.entry("$kind|${phase.name}").let {
                        it.nanos += nanos
                        it.count++
                    }
                    if (kind == "noop" && (tracker?.createdCount ?: 0L) != createdBefore) {
                        LoweringProfiler.count("noop but created elements|" + phase.name, 1)
                    }
                    fingerprint = after
                } else {
                    LoweringProfiler.measure(phase.name) { phase.invoke(phaseConfig, phaserState, context, irFile) }
                }
                if (verify && tracking) {
                    // The summary must cover everything a fresh scan finds, whatever the phase did.
                    val fresh = IrFileSummaryScanner(useFeatures)
                    tracker.suspended { irFile.acceptVoid(fresh) }
                    flushPending(tracker)
                    val missingKinds = fresh.kinds and (scannedKinds or tracker.created).inv()
                    val missingFeatures = fresh.features and (scannedFeatures or tracker.createdFeatures).inv()
                    if (missingKinds != 0L || missingFeatures != 0L) {
                        reportViolation(
                            tracker, "STALE SUMMARY after ${phase.name} in ${irFile.fileEntry.name}: " +
                                    "missing kinds: ${IrElementKinds.describe(missingKinds)}; " +
                                    "missing features: ${IrElementFeatures.describe(missingFeatures)}" +
                                    FilePhaseSkipping.describeFirstElementWith(irFile, missingFeatures),
                            scannedKinds, scannedFeatures
                        )
                        scannedKinds = scannedKinds or missingKinds
                        scannedFeatures = scannedFeatures or missingFeatures
                    }
                }
            }
        } finally {
            if (tracking) {
                flushPending(tracker)
                when (skipMode) {
                    FilePhaseSkipMode.MONOTONE, FilePhaseSkipMode.TRACK_ONLY -> {
                        tracker.carriedKinds = tracker.carriedKinds or tracker.created
                        tracker.carriedFeatures = tracker.carriedFeatures or tracker.createdFeatures
                    }
                    FilePhaseSkipMode.CARRY -> LoweringProfiler.measure("<carry scan>") {
                        tracker.suspended { carryDeclarationsOfOtherFiles(tracker, irFile, useFeatures) }
                    }
                    else -> {}
                }
            }
        }
        LoweringProfiler.measureEmptyTraversals(irFile, "after")
    }

    private fun reportViolation(tracker: IrElementKinds.Tracker, message: String, scannedKinds: Long, scannedFeatures: Long) {
        val details = "$message; scanned kinds: ${IrElementKinds.describe(scannedKinds)}; " +
                "created kinds: ${IrElementKinds.describe(tracker.created)}; " +
                "scanned features: ${IrElementFeatures.describe(scannedFeatures)}; " +
                "created features: ${IrElementFeatures.describe(tracker.createdFeatures)}"
        FilePhaseSkipping.violations += details
        System.err.println(details)
        if (FilePhaseSkipping.throwOnViolation()) error(details)
    }

    override fun getNamedSubphases(startDepth: Int): List<Pair<Int, NamedCompilerPhase<Context, *, *>>> =
        lower.flatMap { it.getNamedSubphases(startDepth) }
}
