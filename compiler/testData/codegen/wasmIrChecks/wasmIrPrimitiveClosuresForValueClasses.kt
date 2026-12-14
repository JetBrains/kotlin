// TARGET_BACKEND: WASM

// WASM_CHECK_NOT_CALLED_IN_FUNCTION: shouldNotBeCalled=kotlin.internal.SharedVariableBox.<init> inFunction=closuredValueClassTest
// WASM_CHECK_CALLED_IN_FUNCTION: shouldBeCalled=kotlin.internal.SharedVariableBoxInt.<init> inFunction=closuredValueClassTest count=1

inline value class SomeValue(val value: Int)

fun closuredValueClassTest(): Int {
    var closured = SomeValue(4)
    id {
        closured = SomeValue(42)
    }
    return closured.value
}

fun id(x: () -> Unit) {
    x()
}


fun box(): String {
    if (closuredValueClassTest() != 42) return "FAIL: closuredValueClassTest"
    return "OK"
}
