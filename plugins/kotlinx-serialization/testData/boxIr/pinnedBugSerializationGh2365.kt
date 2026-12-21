// TARGET_BACKEND: JVM
// WITH_STDLIB
// EXPECTED_COMPILER_CRASH: java.lang.IndexOutOfBoundsException: Index 0 out of bounds for length 0
// EXPECTED_COMPILER_CRASH: formEncodeDecodePropertyCall

// Pinned bug test: the compiler is expected to throw until the issue is fixed.
// Monitors if further changes will affect the current behaviour. Can be redone
// into valid test, when the issue is fixed.
// ISSUE: https://github.com/Kotlin/kotlinx.serialization/issues/2365
// A private property in a generic open serializable base throws
// IndexOutOfBoundsException when generating the serializer of a non-generic subclass.

import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable
open class Parent<T : Any> {
    private lateinit var data: T
}

@Serializable
data class Child(
    val a: String = "x",
    val b: String = "y"
) : Parent<Child>()

fun box(): String {
    val encoded = Json { encodeDefaults = true }.encodeToString(Child())
    if (encoded != """{"a":"x","b":"y"}""") return "Fail: $encoded"
    return "OK"
}
