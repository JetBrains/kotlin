// TARGET_BACKEND: JVM
// WITH_STDLIB
// EXPECTED_COMPILER_CRASH: java.lang.IndexOutOfBoundsException: Index 0 out of bounds for length 0
// EXPECTED_COMPILER_CRASH: formEncodeDecodePropertyCall

// Pinned bug test: the compiler is expected to throw until the issue is fixed.
// Monitors if further changes will affect the current behaviour. Can be redone
// into valid test, when the issue is fixed.
// ISSUE: https://youtrack.jetbrains.com/issue/KT-57774
// A private property in a sealed serializable parent throws IndexOutOfBoundsException
// when generating the serializer of a non-generic subclass.

import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable
sealed interface Element

@Serializable
sealed class Parent<T : Element> : Element {
    @SerialName("c")
    private val children: MutableList<T> = mutableListOf()
}

@Serializable
class Child(val a: Int) : Parent<Element>()

fun box(): String {
    val encoded = Json.encodeToString(Child.serializer(), Child(7))
    val decoded = Json.decodeFromString(Child.serializer(), encoded)
    if (decoded.a != 7) return "Decoded: ${decoded.a}"
    return "OK"
}
