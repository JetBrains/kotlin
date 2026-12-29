// TARGET_BACKEND: NATIVE
@file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)

import kotlin.native.NoInline

private class Failure : Exception()

@NoInline
private fun fail(): Nothing = throw Failure()

@NoInline
private fun rethrow(trace: StringBuilder): Nothing {
    try {
        fail()
    } catch (e: Failure) {
        trace.append("caught ")
        throw e
    } finally {
        trace.append("finally ")
    }
}

fun box(): String {
    val trace = StringBuilder()
    try {
        rethrow(trace)
    } catch (e: Failure) {
        trace.append("outer")
    }
    return if (trace.toString() == "caught finally outer") "OK" else trace.toString()
}
