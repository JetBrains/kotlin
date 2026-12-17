// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE

// MODULE: lib
// FILE: library.kt
package library

fun pureLeaf(n: Int): Int = n + 1

fun pureMid(n: Int): Int = pureLeaf(n) * 2

// MODULE: main(lib)
// FILE: main.kt
import library.pureMid

// FUNCTION_HAS_EFFECTS: function=pureEntry PURE
@JsExport
fun pureEntry(n: Int): Int = pureMid(n)

fun box(): String = "OK"
