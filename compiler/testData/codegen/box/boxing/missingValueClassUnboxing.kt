// ISSUE: KT-69408

// For value classes, JVM backend needs usage of @kotlin.jvm.JvmInline annotation, which is not present in other backends.
// The goal of this test case is to test behavior of IR inliner, which is not being used in JVM backend.
// DONT_TARGET_EXACT_BACKEND: JVM
// IGNORE_BACKEND_MULTI_MODULE: JVM

// FILE: lib.kt
inline value class MyResult<out T> constructor(
    val myValue: T
) {
    inline fun myGet(): T = myValue
}

// FILE: main.kt
fun box(): String {
    val foo: ()->MyResult<String> = { MyResult("OK") }
    return foo().myGet()
}
