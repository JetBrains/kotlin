// IGNORE_BACKEND: JS_IR, JS_IR_ES6
//   KT-65822: JS targets are ignored, as they doesn't support source-binary-source dependencies
// IGNORE_BACKEND: WASM_JS, WASM_WASI
//   Reason: KT-65794
// IGNORE_NATIVE: cacheMode=STATIC_EVERYWHERE && target=linux_x64
// IGNORE_NATIVE: cacheMode=INCREMENTAL_PER_FILE && target=linux_x64
// ISSUE: KT-65669

// SKIP_IR_DESERIALIZATION_CHECKS
// ISSUE: KT-91417
// ^^^ Due to the changes in IR linking, class `Base` from `a` remains in the deserialized IR, and the one from `b`
//     becomes shadowed. Thus, difference in IR dumps before serialization and after deserialization.

// MODULE: a
// FILE: a.kt
abstract class Base {
    open fun foo() {}
}

open class Derived : Base()

// MODULE: b(a)
// FILE: first.kt
class Impl : Derived() {
    override fun foo() {}
}

// FILE: second.kt
abstract class Base {
    open fun foo() {}
}

fun box(): String = "OK"
