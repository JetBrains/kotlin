// LANGUAGE: +JvmOptimizeImmediateRethrowForSuspend
// WITH_COROUTINES
// TREAT_AS_ONE_FILE

suspend fun foo() {}

// Generated: the first resume point is outside of try.
suspend fun bar(): Int {
    foo()
    try {
        foo()
    } catch (e: Exception) {
    }
    return 42
}

// Not generated: the only resume point is inside try.
suspend fun baz() {
    try {
        foo()
    } catch (e: Exception) {
    }
}

fun builder(c: suspend () -> Unit) {}

// Not generated in the template classes: the inliner can regenerate their state machines.
inline fun inlineBuilder(crossinline c: suspend () -> Unit) = builder { c(); c() }

interface Runner {
    suspend fun run()
}

inline fun inlineRunner(crossinline c: suspend () -> Unit) = object : Runner {
    override suspend fun run() { c(); c() }
}

// Not generated: the call site is inline, so the inliner can regenerate the state machine again.
inline fun nestedInlineBuilder(crossinline c: suspend () -> Unit) = inlineBuilder { foo(); c() }

fun test() {
    // Generated.
    builder {
        foo()
        foo()
    }
    // Generated: state 0 and the last resume point are outside of try.
    builder {
        try {
            foo()
        } catch (e: Exception) {
        }
        foo()
    }
    // Generated in the regenerated lambda and in the continuation of the regenerated object.
    inlineBuilder { foo() }
    inlineRunner { foo() }
}

// 5 protected final synthetic canSkipOnFailure\(\)Z
