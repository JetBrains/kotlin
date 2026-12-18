// IGNORE_BACKEND: JS_IR_ES6
// IGNORE_KLIB_BACKEND_ERRORS_WITH_CUSTOM_FIRST_STAGE: ANY:2.5
// KT-91509: Fixed in 2.5.20-Beta1
// ISSUE: KT-91509

// MODULE: lib
// FILE: lib.kt
open class Base<T>(val value: T)

inline fun <R> test(r: R): R = object {
    fun run(): R {
        open class L1<T>(v: T) : Base<T>(v)
        class L2<T>(v: T) : L1<T>(v)
        L2(r)
        return r
    }
}.run()

// MODULE: main(lib)
// FILE: main.kt
fun box(): String = test("OK")
