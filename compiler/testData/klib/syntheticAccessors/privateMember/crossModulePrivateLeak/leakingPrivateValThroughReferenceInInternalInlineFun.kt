// IGNORE_BACKEND: JS_IR, JS_IR_ES6, NATIVE, WASM_JS, WASM_WASI
// IGNORE_KLIB_SYNTHETIC_ACCESSORS_CHECKS: JS_IR, WASM, NATIVE

// MODULE: lib
// FILE: A.kt
class A constructor(val s: String) {
    private val privateVal: String = s

    private inline fun privateInlineFunction() = ::privateVal
    internal inline fun transitiveInlineFunction() = privateInlineFunction()
}

// MODULE: main()(lib)
// FILE: main.kt
fun box(): String {
    return A("OK").transitiveInlineFunction().invoke()
}
