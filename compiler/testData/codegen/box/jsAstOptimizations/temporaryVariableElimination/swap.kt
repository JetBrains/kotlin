// TARGET_BACKEND: JS_IR
// CHECK_OPTIMIZED_JS
// EXPECT_GENERATED_JS: function=swap;box expect=swap.optimized.es6.js TARGET_BACKENDS=JS_IR_ES6
// EXPECT_GENERATED_JS: function=swap;box expect=swap.optimized.js TARGET_BACKENDS=JS_IR

fun swap(a: IntArray, i: Int, j: Int) {
    val temp = a[i]
    a[i] = a[j]
    a[j] = temp
}

fun box(): String {
    val a = intArrayOf(2, 4, 8, 16)
    swap(a, 1, 3)
    if (a[1] != 16 || a[3] != 4) return "fail"
    return "OK"
}
