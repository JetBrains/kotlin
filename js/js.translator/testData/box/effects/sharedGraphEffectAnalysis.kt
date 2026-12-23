// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE

// Checks that shared callee effects are joined independently of sibling order
// and remain correct when another root reuses the same callee.

// FILE: main.kt
// FUNCTION_HAS_EFFECTS: function=rootA WRITE
@JsExport
fun rootA(n: Int): Int = writeLeaf(n) + pureSibling(n)

// FUNCTION_HAS_EFFECTS: function=rootB WRITE
@JsExport
fun rootB(n: Int): Int = pureSibling(n) + writeLeaf(n)

fun box(): String = "OK"

// FILE: helpers.kt
external fun record(): Int

fun writeLeaf(n: Int): Int {
    record()
    return n * 2
}

// FUNCTION_HAS_EFFECTS: function=pureSibling PURE
@JsExport
fun pureSibling(n: Int): Int = n
