// TARGET_BACKEND: JVM
// WITH_STDLIB
// An inline function passes a lambda that captures an inline class value to the object of another inline function.
// The inliner recaptures the value in a field of the regenerated object.

inline fun inner(crossinline f: () -> UInt): () -> UInt = object : () -> UInt {
    override fun invoke(): UInt = f()
}

inline fun outer(u: UInt): () -> UInt = inner { u }

fun box(): String {
    val result = outer(42u)()
    return if (result == 42u) "OK" else "fail: $result"
}
