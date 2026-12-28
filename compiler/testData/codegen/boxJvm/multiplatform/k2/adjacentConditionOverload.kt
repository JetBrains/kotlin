// LANGUAGE: +MultiPlatformProjects +WhenGuards +SmartCastsFromAdjacentWhenConditions
// TARGET_BACKEND: JVM

// MODULE: common
// FILE: common.kt
class Local(val name: String?)
expect class Remote {
    val name: String?
}

fun pick(value: Any?): Boolean = true
fun pick(value: String): Boolean = false

fun local(a: Any) = when (a) {
    is Local if a.name == null -> 0
    is Local if pick(a.name) -> 1
    else -> 2
}

fun remote(a: Any) = when {
    a is Remote && a.name == null -> 0
    a is Remote && pick(a.name) -> 1
    else -> 2
}

// MODULE: jvm()()(common)
// FILE: jvm.kt
actual class Remote {
    private var count = 0
    actual val name: String? get() = if (count++ == 0) "x" else null
}

fun platform(a: Any) = when (a) {
    is Local if a.name == null -> 0
    is Local if pick(a.name) -> 1
    else -> 2
}

fun box(): String {
    val localResult = local(Local("x"))
    val remoteResult = remote(Remote())
    val platformResult = platform(Local("x"))
    if (localResult != 2 || remoteResult != 1 || platformResult != 1) {
        return "Fail: local=$localResult, remote=$remoteResult, platform=$platformResult"
    }
    return "OK"
}
