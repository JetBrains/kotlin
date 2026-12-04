// TARGET_BACKEND: NATIVE
// LANGUAGE: +CompanionBlocks
// MODULE: lib
// FILE: lib.kt
import kotlin.native.concurrent.ThreadLocal

val log = mutableListOf<String>()

fun mark(s: String): String { log += s; return s }

open class LibWithThreadLocalOnly {
    @ThreadLocal
    companion object {
        var x = mark("lib x")
    }
}

// MODULE: main(lib)
// FILE: main.kt
@file:OptIn(ObsoleteWorkersApi::class)

import kotlin.native.concurrent.ThreadLocal
import kotlin.native.concurrent.ObsoleteWorkersApi
import kotlin.native.concurrent.TransferMode
import kotlin.native.concurrent.Worker

open class WithThreadLocalOnly {
    @ThreadLocal
    companion object {
        var x = mark("x")
    }
}

class GlobalOverThreadLocal : WithThreadLocalOnly() {
    companion {
        val y = mark("y")
    }
}

class GlobalOverLibThreadLocal : LibWithThreadLocalOnly() {
    companion {
        val y = mark("lib y")
    }
}

fun check(expected: List<String>, block: () -> Unit): String? {
    log.clear()
    block()
    return if (log == expected) null else "FAIL: expected $expected, got $log"
}

fun onWorker(block: () -> Unit) {
    val worker = Worker.start()
    worker.execute(TransferMode.SAFE, { block }) { it() }.result
    worker.requestTermination().result
}

fun box(): String {
    check(listOf("x", "y")) { GlobalOverThreadLocal.y }?.let { return it }
    check(listOf("lib x", "lib y")) { GlobalOverLibThreadLocal.y }?.let { return it }
    // The globals are already initialized, but the thread locals of the superclasses are not yet initialized on a new thread.
    check(listOf("x")) { onWorker { GlobalOverThreadLocal.y } }?.let { return it }
    check(listOf("lib x")) { onWorker { GlobalOverLibThreadLocal.y } }?.let { return it }
    return "OK"
}
