// ONLY_IR_DCE
// CHECK_OPTIMIZED_JS
// ENABLE_UNUSED_PROPERTY_DCE

// FUNCTION_HAS_EFFECTS: function=read READ
fun read(array: IntArray) = array[0]

fun box(): String {
    if (read(intArrayOf(1, 2)) != 1) return "fail"
    return "OK"
}
