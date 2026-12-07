// DONT_TARGET_EXACT_BACKEND: NATIVE, JS_IR, JS_IR_ES6, WASM_JS, WASM_WASI
// IGNORE_IR_DESERIALIZATION_TEST: JS_IR
// ISSUE: KT-91417
// ^^^ Now, `Host` class from `lib` is always linked. But this confuses FO builder. To be investigated.

// MODULE: lib
// FILE: 2.kt
class Host {
    abstract class B : A()

    abstract class A {
        private val value = "OK"
        fun f() = value
    }
}

// FILE: 3.kt
abstract class C : Host.B()

// MODULE: main(lib)
// FILE: 1.kt
class D : C()

fun box(): String = D().f()

// FILE: 2.kt
class Host {
    abstract class B : A()

    abstract class A {
        private val value = "OK"
        fun f() = value
    }
}
