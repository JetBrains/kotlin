// LANGUAGE: +RichErrors
// ISSUE: KT-93056
// IGNORE_BACKEND: WASM_JS, WASM_WASI
//    ^^^ KT-93105 Support union types is WASM signatures

open class A {
    open fun f(x: Int | RichError) = "fail"
    open fun f(x: String | RichError) = x as String
}

class B : A() {
    override fun f(x: Int | RichError) = "fail"
}

fun box() = B().f("OK")
