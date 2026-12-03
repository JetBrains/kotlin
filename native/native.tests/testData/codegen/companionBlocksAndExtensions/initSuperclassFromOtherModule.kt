// TARGET_BACKEND: NATIVE
// LANGUAGE: +CompanionBlocks
// MODULE: lib
// FILE: lib.kt
import kotlin.native.concurrent.ThreadLocal

var log = ""

open class Trivial

open class IndirectlyTrivial : Trivial()

open class WithGlobal {
    companion {
        val x = run { log += "global;"; "x" }
    }
}

open class IndirectlyWithGlobal : WithGlobal()

open class WithThreadLocal {
    @ThreadLocal
    companion object {
        var x = run { log += "threadLocal;"; "x" }
    }
}

interface WithDefault {
    fun foo() = "foo"

    companion {
        val x = run { log += "interface;"; "x" }
    }
}

// MODULE: main(lib)
// FILE: main.kt
import kotlin.native.concurrent.ThreadLocal

class OverTrivial : IndirectlyTrivial() {
    companion {
        val y = run { log += "y;"; "y" }
    }
}

class ThreadLocalOverTrivial : IndirectlyTrivial() {
    @ThreadLocal
    companion object {
        var y = run { log += "y;"; "y" }
    }
}

class OverGlobal : IndirectlyWithGlobal() {
    companion {
        fun touch() {}
    }
}

class OverThreadLocal : WithThreadLocal() {
    companion {
        fun touch() {}
    }
}

class OverInterface : WithDefault {
    companion {
        fun touch() {}
    }
}

fun check(expected: String, block: () -> Unit): String? {
    log = ""
    block()
    block()
    return if (log == expected) null else "FAIL: expected <$expected>, got <$log>"
}

fun box(): String {
    check("y;") { OverTrivial.y }?.let { return it }
    check("y;") { ThreadLocalOverTrivial.y }?.let { return it }
    check("global;") { OverGlobal.touch(); WithGlobal.x; WithGlobal() }?.let { return it }
    check("threadLocal;") { OverThreadLocal.touch(); WithThreadLocal.x; WithThreadLocal() }?.let { return it }
    check("interface;") { OverInterface.touch(); WithDefault.x }?.let { return it }
    return "OK"
}
