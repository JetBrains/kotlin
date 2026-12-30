// TARGET_BACKEND: JVM
// WITH_STDLIB
// EXPECTED_COMPILER_CRASH: java.lang.IllegalStateException: Serializer for element of type <root>.Data has not been found

// Pinned bug test: the compiler is expected to throw until the issue is fixed.
// Monitors if further changes will affect the current behaviour. Can be redone
// into valid test, when the issue is fixed.
// ISSUE: https://youtrack.jetbrains.com/issue/KT-81774
// A body property with an inferred generic type whose type argument has no
// serializer throws IllegalStateException.

import kotlinx.serialization.*

class Data

@Serializable
class Holder {
    val items = listOf(Data())
}

fun box(): String {
    Holder.serializer()
    return "OK"
}
