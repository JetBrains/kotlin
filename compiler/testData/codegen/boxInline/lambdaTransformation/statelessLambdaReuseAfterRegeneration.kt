// TARGET_BACKEND: JVM

// INDY lambdas are not singletons on Android
// IGNORE_BACKEND: ANDROID

// FILE: 1.kt
fun bar(f: (Array<String>) -> Unit): Any = f

inline fun make(crossinline f: (String) -> Unit): Any = bar { f(it[0]) }

// FILE: 2.kt
private fun getBar() = bar { it.size }

private fun getMake() = make { it.length }

fun box(): String {
    if (getBar() !== getBar()) return "Stateless lambda was not reused"
    if (getMake() !== getMake()) return "Regenerated stateless lambda was not reused"
    if (getMake() === make { it.length }) return "Different lambdas were reused"

    return "OK"
}
