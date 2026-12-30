// TARGET_BACKEND: JVM
// WITH_STDLIB
// EXPECTED_COMPILER_CRASH: java.lang.IndexOutOfBoundsException: Index 0 out of bounds for length 0
// EXPECTED_COMPILER_CRASH: formEncodeDecodePropertyCall

// Pinned bug test: the compiler is expected to throw until the issue is fixed.
// Monitors if further changes will affect the current behaviour. Can be redone
// into valid test, when the issue is fixed.
// ISSUE: https://youtrack.jetbrains.com/issue/KT-73733
// An open property of a generic serializable base class,
// overridden in a subclass, throws IndexOutOfBoundsException.

import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable
open class Base<T>(
    open val value: T,
)

@Serializable
class Child(
    @SerialName("renamed") override val value: String,
) : Base<String>(value)

fun box(): String {
    val encoded = Json.encodeToString(Child.serializer(), Child("x"))
    val decoded = Json.decodeFromString(Child.serializer(), encoded)
    if (decoded.value != "x") return "Decoded: ${decoded.value}"
    return "OK"
}
