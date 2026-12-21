// TARGET_BACKEND: JVM
// WITH_STDLIB
// EXPECTED_COMPILER_CRASH: java.lang.IllegalStateException: Serializer for element of type kotlin.Any has not been found
// EXPECTED_COMPILER_CRASH: Instantiator.argsForContextSerializer

// Pinned bug test: the compiler is expected to throw until the issue is fixed.
// Monitors if further changes will affect the current behaviour. Can be redone
// into valid test, when the issue is fixed.
// ISSUE: https://youtrack.jetbrains.com/issue/KT-89677
// @Contextual on a property bypasses the serializer diagnostic:
// Map<String, Any> is accepted and the compiler throws IllegalStateException.

import kotlinx.serialization.*

@Serializable
class Holder(@Contextual val value: Map<String, Any>)

fun box(): String {
    Holder.serializer()
    return "OK"
}
