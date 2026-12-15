// TARGET_BACKEND: JVM
// WITH_STDLIB
// An anonymous object of an inline function captures a parameter of an inline class type. The inliner regenerates the object.

inline fun wrap(u: UInt): () -> UInt = object : () -> UInt {
    override fun invoke(): UInt = u
}

fun box(): String {
    val result = wrap(42u)()
    return if (result == 42u) "OK" else "fail: $result"
}
