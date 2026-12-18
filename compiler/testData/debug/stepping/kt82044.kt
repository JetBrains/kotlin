// DONT_TARGET_EXACT_BACKEND: JS_IR, JS_IR_ES6
// ^^^ Test hangs while executing the debugger.

// WASM_IGNORE_FOR: mode=single-module
// WASM_IGNORE_FOR: mode=multi-module
// MODULE: a
// FILE: a.kt

inline fun <T, R> T.myLet(block: (T) -> R): R {
    return block(this)
}

// MODULE: b(a)
// FILE: test.kt

fun box(): String {
    "O".myLet {
        val result = it + "K"
        return result
    }
}

// EXPECTATIONS JVM
// test.kt:17 box
// a.kt:10 box
// test.kt:18 box
// test.kt:19 box

// EXPECTATIONS NATIVE
// test.kt:17 box
// a.kt:10 box
// test.kt:18 box
// test.kt:18 box
// test.kt:19 box
// test.kt:21 box

// EXPECTATIONS WASM_JS
// test.kt:17 $box (4, 8)
// a.kt:10 $box (17, 11)
// test.kt:18 $box (21, 26, 21)
// test.kt:19 $box (15, 8)
