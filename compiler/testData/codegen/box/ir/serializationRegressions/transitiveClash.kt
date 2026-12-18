// IGNORE_BACKEND: WASM_WASI
// WASM_MUTE_REASON: SERIALIZATION_REGRESSION: Conflicting overloads: public fun foo(): String defined in pkg in file lib1.kt, public fun foo(): String defined in pkg in file main.kt (6,1)
// WASM_IGNORE_FOR: mode=regular
// WASM_IGNORE_FOR: mode=multi-module
// WASM_IGNORE_FOR: mode=single-module
// JS_IR error: Cross module dependency resolution failed due to signature 'pkg/foo|-1041209573719867811[0]' redefinition
// IGNORE_BACKEND: JS_IR
// IGNORE_BACKEND: JS_IR_ES6
// NATIVE error caused by `foo()` clash: kotlin.AssertionError: Test failed with: 42K. Expected <OK>, actual <42K>.
// DONT_TARGET_EXACT_BACKEND: NATIVE

// SKIP_IR_DESERIALIZATION_CHECKS
// ISSUE: KT-91417
// ^^^ Due to the changes in IR linking, function `foo` from `lib1` remains in the deserialized IR, and the one from `lib2`
//     becomes shadowed. Thus, difference in IR dumps before serialization and after deserialization.

// MODULE: lib1
// FILE: lib1.kt
package pkg

fun foo(): String { return "O" }

// MODULE: lib2(lib1)
// FILE: lib2.kt
package pkg

fun bar(): String { return foo() + "K" }

// MODULE: main(lib2)
// FILE: main.kt

package pkg

fun foo(): String { return "42" }

fun box(): String {

    if (foo() != "42") return "FAIL: ${foo()}"

    return bar()
}
