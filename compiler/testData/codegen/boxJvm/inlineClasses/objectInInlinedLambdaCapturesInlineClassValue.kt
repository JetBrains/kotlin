// TARGET_BACKEND: JVM
// WITH_STDLIB
// An object in a lambda of an inline function captures an inline class value. The inliner regenerates the object.

inline fun runInObject(crossinline f: () -> Int): () -> Int = object : () -> Int {
    override fun invoke(): Int = f()
}

fun caller(u: UInt): () -> Int = runInObject {
    object { fun get() = u.toInt() }.get()
}

fun box(): String {
    val result = caller(42u)()
    return if (result == 42) "OK" else "fail: $result"
}
