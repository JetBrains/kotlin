// NATIVE error: static cache is broken: ld.gold invocation reported errors. Please try to disable compiler caches and rerun the build.
// DONT_TARGET_EXACT_BACKEND: NATIVE
// IGNORE_BACKEND: JS_IR, JS_IR_ES6

// KT-65416
// IGNORE_BACKEND: WASM_JS, WASM_WASI

// SKIP_IR_DESERIALIZATION_CHECKS
// ISSUE: KT-91417
// ^^^ Due to the changes in IR linking, class `A` from `lib` remains in the deserialized IR, and the one from `main`
//     becomes shadowed. Thus, difference in IR dumps before serialization and after deserialization.

// MODULE: lib
// FILE: 2.kt
abstract class A {
    protected lateinit var value: String
    fun f() = value
}

abstract class B : A() {
    init {
        value = "OK"
    }
}

// FILE: 3.kt
abstract class C : B()

// MODULE: main(lib)
// FILE: 1.kt
class D : C()

fun box(): String = D().f()

// FILE: 2.kt
abstract class A {
    protected lateinit var value: String
    fun f() = value
}

abstract class B : A() {
    init {
        value = "OK"
    }
}
