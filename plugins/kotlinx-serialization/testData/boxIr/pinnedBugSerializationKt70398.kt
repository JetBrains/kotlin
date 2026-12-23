// TARGET_BACKEND: JVM
// WITH_STDLIB
// EXPECTED_COMPILER_CRASH: java.lang.IllegalStateException: No dispatch receiver parameter for FUN KOTLINX_SERIALIZATION
// EXPECTED_COMPILER_CRASH: write$Self

// Pinned bug test: the compiler is expected to throw until the issue is fixed.
// Monitors if further changes will affect the current behaviour. Can be redone
// into valid test, when the issue is fixed.
// ISSUE: https://youtrack.jetbrains.com/issue/KT-70398
// A local serializable class whose property default value captures a parameter of the
// enclosing function throws IllegalStateException.

import kotlinx.serialization.*
import kotlinx.serialization.json.*

private val json = Json { encodeDefaults = true }

fun encodeLocal(captured: Long): String {
    @Serializable
    class Local(val value: Long = captured)

    return json.encodeToString(Local.serializer(), Local())
}

fun box(): String {
    val encoded = encodeLocal(7)
    if (encoded != """{"value":7}""") return "Fail: $encoded"
    return "OK"
}
