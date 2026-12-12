// IGNORE_BACKEND: JS_IR, JS_IR_ES6, NATIVE, WASM_JS, WASM_WASI
// IGNORE_KLIB_SYNTHETIC_ACCESSORS_CHECKS: JS_IR, WASM, NATIVE
import kotlin.reflect.KFunction1

// MODULE: lib
// FILE: A.kt
class A private constructor(val s: String) {
    constructor(): this("")

    private inline fun privateInlineFunction(): KFunction1<String, A> = ::A
    internal inline fun transitiveInlineFunction() = privateInlineFunction()
}

// MODULE: main()(lib)
// FILE: main.kt
fun box(): String {
    return A().transitiveInlineFunction().invoke("OK").s
}
