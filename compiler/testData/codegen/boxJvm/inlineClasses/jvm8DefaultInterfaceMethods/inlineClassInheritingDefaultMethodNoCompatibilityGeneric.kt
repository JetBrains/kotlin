// JVM_DEFAULT_MODE: no-compatibility
// TARGET_BACKEND: JVM
// JVM_TARGET: 1.8

interface I {
    fun foo(): A<String> = A("OK")
}

inline value class A<T: String>(val x: T): I { }

fun box() = A("").foo().x
