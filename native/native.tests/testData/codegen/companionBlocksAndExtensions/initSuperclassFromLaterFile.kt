// TARGET_BACKEND: NATIVE
// LANGUAGE: +CompanionBlocks
// FILE: a.kt
import kotlin.native.concurrent.ThreadLocal

class OverCompanionObject : IndirectlyWithCompanionObject() {
    companion {
        fun touch() {}
    }
}

class OverThreadLocal : WithThreadLocal() {
    companion {
        fun touch() {}
    }
}

class ThreadLocalOverTrivial : Trivial() {
    @ThreadLocal
    companion object {
        var y = run { log += "y;"; "y" }
    }
}

// FILE: b.kt
open class IndirectlyWithCompanionObject : WithCompanionObject()

// FILE: c.kt
import kotlin.native.concurrent.ThreadLocal

var log = ""

open class Trivial

open class WithCompanionObject {
    companion object {
        val x = run { log += "companion;"; "x" }
    }
}

open class WithThreadLocal {
    @ThreadLocal
    companion object {
        var x = run { log += "threadLocal;"; "x" }
    }
}

// FILE: main.kt
fun check(expected: String, block: () -> Unit): String? {
    log = ""
    block()
    block()
    return if (log == expected) null else "FAIL: expected <$expected>, got <$log>"
}

fun box(): String {
    check("companion;") { OverCompanionObject.touch(); WithCompanionObject.x }?.let { return it }
    check("threadLocal;") { OverThreadLocal.touch(); WithThreadLocal.x }?.let { return it }
    check("y;") { ThreadLocalOverTrivial.y }?.let { return it }
    return "OK"
}
