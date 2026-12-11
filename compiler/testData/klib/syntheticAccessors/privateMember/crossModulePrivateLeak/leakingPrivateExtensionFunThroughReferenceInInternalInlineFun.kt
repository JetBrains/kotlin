// IGNORE_BACKEND: JS_IR, JS_IR_ES6, NATIVE, WASM_JS, WASM_WASI
// IGNORE_KLIB_SYNTHETIC_ACCESSORS_CHECKS: JS_IR, WASM, NATIVE
// MODULE: lib
// FILE: A.kt
private fun Int.privateExtensionFun(s: String) = s

private inline fun privateInlineFunction() = Int::privateExtensionFun
internal inline fun transitiveInlineFunction() = privateInlineFunction()

// MODULE: main()(lib)
// FILE: main.kt
fun box(): String {
    return transitiveInlineFunction().invoke(1, "OK")
}
