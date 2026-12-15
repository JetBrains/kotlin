// TARGET_BACKEND: JVM
// WITH_STDLIB
// The default lambda of an inline function captures a parameter of an inline class type.

inline fun bar(u: UInt, f: () -> UInt = { u }): UInt = f()

fun box(): String {
    val result = bar(42u)
    return if (result == 42u) "OK" else "fail: $result"
}
