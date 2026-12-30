// TARGET_BACKEND: JVM
// WITH_STDLIB
// FULL_JDK

// Pinned bug test: asserts the current (buggy) behaviour. Monitors if further changes
// will affect it. Can possibly be redone into a valid test, when the issue is fixed.
// ISSUE: https://github.com/Kotlin/kotlinx.serialization/issues/2857
// A @Serializable object that obtains its own serializer reflectively while initializing
// hits NullPointerException for not yet initialized $cachedSerializer$delegate.

import kotlinx.serialization.*
import kotlin.reflect.KClass

class DeepLink(route: KClass<*>) {
    @OptIn(InternalSerializationApi::class)
    val serializer = route.serializer()
}

inline fun <reified T : Any> deepLink() = DeepLink(T::class)

@Serializable
data object Route {
    @Transient
    val link = deepLink<Route>()
}

fun box(): String {
    try {
        Route.toString()
        return "Fail: initialization succeeded"
    } catch (e: ExceptionInInitializerError) {
        val chain = generateSequence<Throwable>(e) { it.cause }.toList()
        val root = chain.last()
        if (root !is NullPointerException) return "Fail: $chain"
        val msg = root.message
        if (msg != null && !msg.contains("\$cachedSerializer\$delegate")) return "Fail: $msg"
    }
    return "OK"
}
