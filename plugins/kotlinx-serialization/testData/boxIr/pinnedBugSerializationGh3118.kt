// TARGET_BACKEND: JVM
// WITH_STDLIB

// Pinned bug test: asserts the current (buggy) behaviour. Monitors if further changes
// will affect it. Can possibly be redone into a valid test, when the issue is fixed.
// ISSUE: https://github.com/Kotlin/kotlinx.serialization/issues/3118
// Generic subclass of a sealed class with a nullable type argument is generated with
// non-null serializer for T and leads to NullPointerException when the value is null.

import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable
sealed class TypedSealedClass<out T> {
    @Serializable
    data class Child<out T>(val value: T) : TypedSealedClass<T>()
}

@Serializable
class Holder(val value: TypedSealedClass<String?>)

fun box(): String {
    try {
        Json.encodeToString(Holder(TypedSealedClass.Child(null)))
        return "Fail: encode succeeded"
    } catch (e: NullPointerException) {
        if (!e.message!!.contains("StringSerializer.serialize")) return "Fail: ${e.message}"
    }
    return "OK"
}
