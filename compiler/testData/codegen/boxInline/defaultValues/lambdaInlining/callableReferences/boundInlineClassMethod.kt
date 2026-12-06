// SKIP_INLINE_CHECK_IN: inlineFun$default
// FILE: 1.kt
package test

inline value class C(val x: String) {
    fun f() = x.toString()
}

inline fun inlineFun(lambda: () -> String = C("OK")::f): String = lambda()

// FILE: 2.kt
import test.*

fun box(): String = inlineFun()
