// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE
// DISABLE_IR_VISIBILITY_CHECKS: ANY

// FUNCTION_HAS_EFFECTS: function=markedMul PURE
@Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
@JsExport
fun markedMul(a: Int, b: Int): Int = imul(a, b)

// FUNCTION_HAS_EFFECTS: function=markedType PURE
@JsExport
fun markedType(value: Any?): String = jsTypeOf(value)

fun box(): String = "OK"
