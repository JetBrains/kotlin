// TARGET_BACKEND: JVM

// INDY lambdas are not singletons on Android
// IGNORE_BACKEND: ANDROID

// FILE: 1.kt
fun interface Action {
    fun run()
}

fun interface SuspendAction {
    suspend fun run()
}

fun bar(f: Action): Any = f
fun barSuspend(f: SuspendAction): Any = f

inline fun make(crossinline f: () -> Unit): Any = bar { f() }
inline fun makeSuspend(crossinline f: suspend () -> Unit): Any = barSuspend { f() }

// FILE: 2.kt
private fun getBar() = bar { }
private fun getMake() = make { }
private fun getBarSuspend() = barSuspend { }
private fun getMakeSuspend() = makeSuspend { }

fun box(): String {
    if (getBar() !== getBar()) return "Stateless SAM was not reused"
    if (getMake() !== getMake()) return "Regenerated stateless SAM was not reused"
    if (getMake() === make { }) return "Different SAMs were reused"

    if (getBarSuspend() !== getBarSuspend()) return "Stateless suspend SAM was not reused"
    if (getMakeSuspend() !== getMakeSuspend()) return "Regenerated stateless suspend SAM was not reused"
    if (getMakeSuspend() === makeSuspend { }) return "Different suspend SAMs were reused"

    return "OK"
}
