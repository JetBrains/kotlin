/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.fir.resolve.calls.stages

import org.jetbrains.kotlin.fir.resolve.calls.ResolutionContext
import org.jetbrains.kotlin.fir.resolve.calls.candidate.Candidate
import org.jetbrains.kotlin.fir.resolve.calls.candidate.CheckerSinkImpl
import org.jetbrains.kotlin.fir.resolve.inference.inferenceLogger
import org.jetbrains.kotlin.resolve.calls.tower.CandidateApplicability
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED
import kotlin.coroutines.intrinsics.startCoroutineUninterceptedOrReturn
import kotlin.coroutines.resume

class ResolutionStageRunner {
    private object Completion : Continuation<Unit> {
        override val context: CoroutineContext get() = EmptyCoroutineContext

        override fun resumeWith(result: Result<Unit>) {
            result.getOrThrow()
        }
    }

    fun processCandidate(
        candidate: Candidate,
        context: ResolutionContext,
        stopOnFirstError: Boolean = true,
        runAdditionalStages: Boolean = false,
    ): CandidateApplicability {
        val sink = CheckerSinkImpl(candidate, stopOnFirstError = stopOnFirstError)
        val inferenceLogger = candidate.callInfo.session.inferenceLogger
        inferenceLogger?.logCandidate(candidate)

        val result = suspend {
            // Multiple runs on the same candidate are possible,
            // that's why we have to skip already processed stages on the next run.
            // Neither regular `for` loop nor iterating by index don't work here,
            // because we have to start from the next unprocessed stage and mutate `Candidate.passedStages` on every iteration.
            val resolutionSequence = candidate.callInfo.callKind.let {
                if (runAdditionalStages) it.resolutionSequenceWithAdditionalStages
                else it.resolutionSequence
            }
            while (candidate.passedStages < resolutionSequence.size) {
                val nextStage = resolutionSequence[candidate.passedStages++]
                inferenceLogger?.logStage("Resolution Stages > ${nextStage::class.simpleName}", candidate.system)
                nextStage.check(candidate, sink = sink, context = context)
            }
        }.startCoroutineUninterceptedOrReturn(Completion)
        if (result !== COROUTINE_SUSPENDED) return candidate.lowestApplicability

        /* Only a yielding stage installs a continuation. Most candidates finish synchronously. */
        while (candidate.isSuccessful) {
            val continuation = sink.continuation ?: break
            sink.continuation = null
            continuation.resume(Unit)
        }
        return candidate.lowestApplicability
    }
}
