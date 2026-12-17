/*
 * Copyright 2010-2018 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license
 * that can be found in the LICENSE file.
 */

package kotlin.coroutines.native.internal

import kotlin.coroutines.*
import kotlin.coroutines.intrinsics.*
import kotlin.internal.UsedFromCompilerGeneratedCode

@SinceKotlin("1.3")
@UsedFromCompilerGeneratedCode
internal abstract class BaseContinuationImpl(
    // This is `public val` so that it is private on JVM and cannot be modified by untrusted code, yet
    // it has a public getter (since even untrusted code is allowed to inspect its call stack).
    public val completion: Continuation<Any?>?
) : Continuation<Any?>, Serializable {
    /**
     * The state of the state machine. The compiler stores the address of the resume point here, or 0 for the start of the function.
     * A non-negative value means that [invokeSuspend] called with a failed result in the current state
     * immediately throws the exception passed to it (the suspension point is not in a try block).
     *
     * Hand-written subclasses in stdlib can use other values.
     */
    @UsedFromCompilerGeneratedCode
    protected var label: Long = 0

    // This implementation is final. This fact is used to unroll resumeWith recursion.
    public final override fun resumeWith(result: Result<Any?>) {
        // Invoke "resume" debug probe only once, even if previous frames are "resumed" in the loop below, too
        probeCoroutineResumed(this)
        // This loop unrolls recursion in current.resumeWith(param) to make saner and shorter stack traces on resume
        var current = this
        var param = result
        if (result.isFailure) {
            current = skipRethrowingFrames(current, result) ?: return
        }
        while (true) {
            with(current) {
                val completion = completion!! // fail fast when trying to resume continuation without completion
                val outcome: Result<Any?> = try {
                    val outcome = invokeSuspend(param)
                    if (outcome === COROUTINE_SUSPENDED) return
                    Result.success(outcome)
                } catch (exception: Throwable) {
                    releaseIntercepted()
                    param = Result.failure(exception)
                    current = skipRethrowingFrames(completion, param) ?: return
                    continue
                }
                releaseIntercepted() // this state machine instance is terminating
                if (completion is BaseContinuationImpl) {
                    // unrolling recursion via loop
                    current = completion
                    param = outcome
                } else {
                    // top-level completion reached -- invoke and return
                    completion.resumeWith(outcome)
                    return
                }
            }
        }
    }

    /**
     * Finds the first continuation that does more with the exception than rethrow it. It is one of these:
     *   * A continuation that is not a BaseContinuationImpl. It is resumed with [failure], and the function returns null.
     *   * A BaseContinuationImpl that is suspended in a try block (negative [label]).
     *
     * This function is separate from [resumeWith] to keep the loop there simple. When it was inlined there,
     * the path without failures became about 5% slower.
     */
    private tailrec fun skipRethrowingFrames(start: Continuation<Any?>, failure: Result<Any?>): BaseContinuationImpl? {
        if (start !is BaseContinuationImpl) {
            start.resumeWith(failure)
            return null
        }
        if (start.label < 0) {
            return start
        }
        val completion = start.completion!!
        start.releaseIntercepted() // this state machine instance is terminating
        return skipRethrowingFrames(completion, failure)
    }

    protected abstract fun invokeSuspend(result: Result<Any?>): Any?

    protected open fun releaseIntercepted() {
        // does nothing here, overridden in ContinuationImpl
    }

    public open fun create(completion: Continuation<*>): Continuation<Unit> {
        throw UnsupportedOperationException("create(Continuation) has not been overridden")
    }

    public open fun create(value: Any?, completion: Continuation<*>): Continuation<Unit> {
        throw UnsupportedOperationException("create(Any?;Continuation) has not been overridden")
    }

    public override fun toString(): String {
        // todo: how continuation shall be rendered?
        return "Continuation @ ${this::class.simpleName}"
    }
}

@SinceKotlin("1.3")
// State machines for named restricted suspend functions extend from this class
@UsedFromCompilerGeneratedCode
internal abstract class RestrictedContinuationImpl(
    completion: Continuation<Any?>?
) : BaseContinuationImpl(completion) {
    init {
        completion?.let {
            require(it.context === EmptyCoroutineContext) {
                "Coroutines with restricted suspension must have EmptyCoroutineContext"
            }
        }
    }

    public override val context: CoroutineContext
        get() = EmptyCoroutineContext
}

@SinceKotlin("1.3")
@UsedFromCompilerGeneratedCode
// State machines for named suspend functions extend from this class
internal abstract class ContinuationImpl(
    completion: Continuation<Any?>?,
    private val _context: CoroutineContext?
) : BaseContinuationImpl(completion) {
    constructor(completion: Continuation<Any?>?) : this(completion, completion?.context)

    public override val context: CoroutineContext
        get() = _context!! 

    private var intercepted: Continuation<Any?>? = null

    public fun intercepted(): Continuation<Any?> =
        intercepted
            ?: (context[ContinuationInterceptor]?.interceptContinuation(this) ?: this)
                .also { intercepted = it }

    protected override fun releaseIntercepted() {
        val intercepted = intercepted
        if (intercepted != null && intercepted !== this) {
            context[ContinuationInterceptor]!!.releaseInterceptedContinuation(intercepted)
        }
        this.intercepted = CompletedContinuation // just in case
    }
}

internal object CompletedContinuation : Continuation<Any?> {
    override val context: CoroutineContext
        get() = error("This continuation is already complete")

    override fun resumeWith(result: Result<Any?>) {
        error("This continuation is already complete")
    }

    override fun toString(): String = "This continuation is already complete"
}
