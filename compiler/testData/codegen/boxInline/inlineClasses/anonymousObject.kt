// NO_CHECK_LAMBDA_INLINING
// FILE: 1.kt

package test

inline value class IC(val value: Any)

inline fun <reified T> f(a: IC): () -> T = {
    a.value as T
}

// FILE: 2.kt

import test.*

fun box(): String = f<String>(IC("OK"))()
