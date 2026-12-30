// TARGET_BACKEND: JVM
// WITH_STDLIB

// Pinned bug test: asserts the current (buggy) behaviour. Monitors if further changes
// will affect it. Can possibly be redone into a valid test, when the issue is fixed.
// ISSUE: https://youtrack.jetbrains.com/issue/KT-81747
// Star-projected generic sealed base with a generic inheritor: the plugin substitutes
// UnitSerializer for the type parameter, making both encode and decode fail.
// A non-generic inheritor of the same base works.

import kotlinx.serialization.*
import kotlinx.serialization.json.*

@Serializable
sealed class ConcreteBase<T>

@Serializable
class ConcreteImpl(val a: Int) : ConcreteBase<Int>()

@Serializable
class ConcreteHolder(val base: ConcreteBase<*>)

@Serializable
sealed class GenericBase<T>

@Serializable
class GenericImpl<T>(val a: T) : GenericBase<T>()

@Serializable
class GenericHolder(val base: GenericBase<*>)

fun box(): String {
    val control = Json.encodeToString(ConcreteHolder(ConcreteImpl(1)))
    if (control != """{"base":{"type":"ConcreteImpl","a":1}}""") return "Fail control: $control"
    val decodedControl = Json.decodeFromString<ConcreteHolder>(control).base
    if (decodedControl !is ConcreteImpl || decodedControl.a != 1) return "Fail control decode: $decodedControl"

    try {
        Json.encodeToString(GenericHolder(GenericImpl(2)))
        return "Fail: encode succeeded"
    } catch (e: ClassCastException) {
        if (!e.message!!.contains("kotlin.Unit")) return "Fail encode: ${e.message}"
    }

    try {
        Json.decodeFromString<GenericHolder>("""{"base":{"type":"GenericImpl","a":2}}""")
        return "Fail: decode succeeded"
    } catch (e: SerializationException) {
        if (!e.message!!.contains("Expected start of the object '{', but had '2'")) return "Fail decode: ${e.message}"
    }
    return "OK"
}
