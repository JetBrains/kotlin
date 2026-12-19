// IGNORE_NATIVE: cacheMode=STATIC_EVERYWHERE && target=linux_x64
// IGNORE_NATIVE: cacheMode=INCREMENTAL_PER_FILE && target=linux_x64

// ISSUE: KT-33411, KT-66338

// DONT_TARGET_EXACT_BACKEND: NATIVE
// ISSUE: KT-91417
// ^^^ This test fails on Linux with enabled caches for user libraries in old Native test infrastructure, and thus is
//     muted with the appropriate `IGNORE_NATIVE` directives. At the same time it succeeds on Linux w/ caches in
//     new Native test infrastructure.

// MODULE: m1
// FILE: m1.kt
fun f() {}
fun getO() = "O"

// MODULE: m2
// FILE: m2.kt
fun f() {}
fun getK() = "K"

// MODULE: main(m1)(m2)
// FILE: main.kt

fun box(): String {
    f()
    return getO() + getK()
}
