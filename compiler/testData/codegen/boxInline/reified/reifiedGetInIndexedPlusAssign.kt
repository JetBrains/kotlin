// IGNORE_KLIB_BACKEND_ERRORS_WITH_CUSTOM_FIRST_STAGE: ANY:2.4,2.5
// ^^^ Not a backward compatibility breach, but an effect of the regression test added for KT-91906:
//     K2 frontend before 2.5.20 drops the resolved type arguments of the `get` call in `a[i] += x`,
//     so the KLIB it produces is already wrong.
//     The test fails the same way when both stages are 2.5.0.
// FILE: 1.kt

package test

class M {
    val m = IntArray(1)
}

inline operator fun <reified T> M.get(a: T): Int {
    if ("" !is T) throw AssertionError()
    return m[0]
}

operator fun M.set(a: Any, v: Int) {
    m[0] = v
}

// FILE: 2.kt

import test.*

fun box(): String {
    val m = M()
    m["a"] += 10
    return if (m.m[0] == 10) "OK" else "Fail: ${m.m[0]}"
}
