// WITH_STDLIB
// WITH_REFLECT
// TARGET_BACKEND: JVM

@file:OptIn(kotlinx.serialization.InternalSerializationApi::class)

import kotlinx.serialization.Serializable
import kotlinx.serialization.internal.NamedCompanion

@Serializable
class WithExplicitNamedCompanion(val value: Int) {
    @NamedCompanion
    companion object Named
}

@Serializable
sealed interface SealedWithExplicitNamedCompanion {
    @NamedCompanion
    companion object Named
}

fun box(): String {
    val companions = listOf(
        WithExplicitNamedCompanion.Named::class,
        SealedWithExplicitNamedCompanion.Named::class
    )
    for (companion in companions) {
        val count = companion.annotations.count { it is NamedCompanion }
        if (count != 1) return "Expected one NamedCompanion annotation on $companion, got $count"
    }
    return "OK"
}
