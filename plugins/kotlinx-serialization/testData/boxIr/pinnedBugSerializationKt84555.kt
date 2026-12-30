// TARGET_BACKEND: JVM
// WITH_STDLIB
// EXPECTED_COMPILER_CRASH: java.lang.IllegalStateException: Serializer for element of type <root>.Data has not been found
// EXPECTED_COMPILER_CRASH: Instantiator.argsForContextSerializer

// Pinned bug test: the compiler is expected to throw until the issue is fixed.
// Monitors if further changes will affect the current behaviour. Can be redone
// into valid test, when the issue is fixed.
// ISSUE: https://youtrack.jetbrains.com/issue/KT-84555
// A property whose type is a parameterized typealias listed in
// @file:UseContextualSerialization is not checked for serializability
// and throws IllegalStateException instead of triggering a diagnostic.

@file:UseContextualSerialization(DataBox::class)

import kotlinx.serialization.*

class Data
class Box<T>(val value: T)

typealias DataBox = Box<Data>

@Serializable
class Holder(val value: DataBox)

fun box(): String {
    Holder.serializer()
    return "OK"
}
