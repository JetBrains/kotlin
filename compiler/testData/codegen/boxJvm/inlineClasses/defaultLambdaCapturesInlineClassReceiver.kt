// TARGET_BACKEND: JVM
// WITH_STDLIB
// The default lambda of an inline extension function captures the extension receiver of an inline class type.

inline fun UInt.withDefault(f: () -> UInt = { this }): UInt = f()

fun box(): String {
    val result = 42u.withDefault()
    return if (result == 42u) "OK" else "fail: $result"
}
