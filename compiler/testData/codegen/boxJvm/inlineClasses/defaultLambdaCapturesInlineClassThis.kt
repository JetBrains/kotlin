// TARGET_BACKEND: JVM
// WITH_STDLIB
// The default lambda of an inline member of an inline class captures `this`.

@JvmInline
value class V(val x: Int) {
    inline fun foo(f: () -> Int = { x }): Int = f()
}

fun box(): String {
    val result = V(42).foo()
    return if (result == 42) "OK" else "fail: $result"
}
