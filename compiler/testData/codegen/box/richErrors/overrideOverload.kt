// LANGUAGE: +RichErrors
// ISSUE: KT-93056
// IGNORE_BACKEND: JVM, JS_IR, JS_IR_ES6, WASM_JS, WASM_WASI, NATIVE

open class A {
    open fun f(x: Int | RichError) = "fail"
    open fun f(x: String | RichError) = x as String
}

class B : A() {
    override fun f(x: Int | RichError) = "fail"
}

fun box() = B().f("OK")
